using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json.Nodes;
using Mayhem.Launcher.Core;

// 패키지 없는 테스트 실행기: dotnet run --project shared/dotnet/Mayhem.Launcher.Core.Tests (실패 시 종료 코드 1)
var tests = new List<(string Name, Func<Task> Body)>
{
	("example manifest is valid", Tests.ExampleIsValid),
	("unsafe names, http, hash, duplicates rejected", Tests.RulesRejectBadEntries),
	("version compatibility = MAJOR.MINOR", Tests.Compatibility),
	("SafePath stays inside the folder", Tests.SafePathStaysInside),
	("sync downloads, verifies and cleans only own files", Tests.SyncDownloadsAndCleans),
	("sync keeps old files when any download fails", Tests.SyncAtomicOnFailure),
	("redirect to http is rejected", Tests.RedirectToHttpRejected),
	("profile upsert keeps other profiles", Tests.ProfileUpsert),
	("default language only for a new game folder", Tests.DefaultLanguage),
	("EULA written only on request", Tests.Eula),
	("java release file is read", Tests.JavaInspect),
	("launcher manifest example valid, bad entries rejected", Tests.LauncherManifestRules),
	("launcher update: newer only, verified replace, cleanup", Tests.LauncherSelfUpdate),
	("launcher update keeps exe on hash mismatch", Tests.LauncherUpdateMismatch),
	("world reset backs up the world and sets the seed", Tests.WorldReset),
	("server port is read, validated and only its line changes", Tests.ServerPortProperty),
	("sync reports download progress", Tests.SyncProgress),
	("release history: versions, local dates and note lines", Tests.History),
};
// --online: 실제 meta.fabricmc.net·Java로 점검(EULA는 동의하지 않는다). 인자: --online <mayhem JAR> <fabric-api JAR>
if (args.Length == 3 && args[0] == "--online")
{
	tests = [("online: Fabric client version + server boots with mods (no EULA)", () => Tests.Online(args[1], args[2]))];
}
// --release <manifest URL> [이전 manifest URL]: 실제 Release에서 받아 임시 폴더에 동기화(두 번째는 모두 최신이어야 함).
// 이전 URL을 주면 그 버전을 먼저 설치한 뒤 업데이트하고, 예전 모드 JAR이 정리되는지도 확인한다.
if (args.Length is 2 or 3 && args[0] == "--release")
{
	string? previous = args.Length == 3 ? args[2] : null;
	tests = [("release: download and verify from " + args[1], () => Tests.Release(args[1], previous))];
}
int failed = 0;
foreach (var (name, body) in tests)
{
	try
	{
		await body();
		Console.WriteLine($"PASS {name}");
	}
	catch (Exception e)
	{
		failed++;
		Console.WriteLine($"FAIL {name}: {e.Message}");
	}
}
Console.WriteLine($"{tests.Count - failed}/{tests.Count} passed");
return failed == 0 ? 0 : 1;

static class Tests
{
	static string ExamplePath()
	{
		for (var dir = new DirectoryInfo(AppContext.BaseDirectory); dir is not null; dir = dir.Parent)
		{
			string candidate = Path.Combine(dir.FullName, "shared", "manifest.example.json");
			if (File.Exists(candidate))
			{
				return candidate;
			}
		}
		throw new FileNotFoundException("shared/manifest.example.json");
	}

	static JsonObject Example() => (JsonObject)JsonNode.Parse(File.ReadAllText(ExamplePath()))!;

	static void Require(bool condition, string message)
	{
		if (!condition)
		{
			throw new Exception(message);
		}
	}

	static List<string> Errors(Action<JsonObject> mutate)
	{
		var json = Example();
		mutate(json);
		return ManifestValidator.Parse(json.ToJsonString()).Errors.ToList();
	}

	public static Task ExampleIsValid()
	{
		var (manifest, errors) = ManifestValidator.Parse(File.ReadAllText(ExamplePath()));
		Require(manifest is not null && errors.Count == 0, string.Join("; ", errors));
		Require(manifest!.ModFile.Name == "mayhem-0.1.0.jar", "mod file");
		return Task.CompletedTask;
	}

	public static Task RulesRejectBadEntries()
	{
		foreach (string bad in new[] { "../mayhem.jar", "mods/mayhem.jar", "..\\x.jar", "a..b.jar", "mayhem.zip", ".hidden.jar" })
		{
			Require(Errors(j => j["files"]![0]!["name"] = bad).Count > 0, "name " + bad);
		}
		Require(Errors(j => j["files"]![0]!["url"] = "http://example.com/x.jar").Count > 0, "http");
		Require(Errors(j => j["files"]![0]!["sha256"] = new string('A', 64)).Count > 0, "uppercase sha");
		Require(Errors(j => j["files"]![1]!["name"] = "MAYHEM-0.1.0.jar").Count > 0, "duplicate (case-insensitive)");
		Require(Errors(j => j["files"]![1]!["type"] = "mod").Count > 0, "two mods");
		Require(Errors(j => j["extra"] = 1).Count > 0, "unknown field");
		Require(Errors(j => j["files"]![0]!["size"] = true).Count > 0, "bool size");
		Require(Errors(j => j["version"] = "1.0").Count > 0, "version");
		return Task.CompletedTask;
	}

	public static Task Compatibility()
	{
		Require(ManifestValidator.Compatible("0.1.0", "0.1.7") && !ManifestValidator.Compatible("0.1.0", "0.2.0")
				&& !ManifestValidator.Compatible("1.1.0", "0.1.0") && !ManifestValidator.Compatible("0.1.0", "x"), "rule");
		return Task.CompletedTask;
	}

	public static Task SafePathStaysInside()
	{
		string dir = TempDir();
		Require(ModSync.SafePath(dir, "a.jar") == Path.Combine(Path.GetFullPath(dir), "a.jar"), "inside");
		Require(Throws(() => ModSync.SafePath(dir, "..\\a.jar")) && Throws(() => ModSync.SafePath(dir, "C:\\a.jar")), "escape");
		return Task.CompletedTask;
	}

	public static async Task SyncDownloadsAndCleans()
	{
		string mods = TempDir();
		byte[] mod = Encoding.UTF8.GetBytes("mod v1");
		byte[] api = Encoding.UTF8.GetBytes("fabric api");
		var http = Fake(new() { ["https://h/mayhem-0.1.0.jar"] = mod, ["https://h/api.jar"] = api });
		File.WriteAllText(Path.Combine(mods, "user-mod.jar"), "mine");
		var sync = new ModSync(http);
		var r1 = await sync.SyncAsync(Manifest("0.1.0", ("mod", "mayhem-0.1.0.jar", mod), ("dependency", "api.jar", api)), mods);
		Require(r1.Downloaded.Count == 2 && File.ReadAllBytes(Path.Combine(mods, "api.jar")).SequenceEqual(api), "downloaded");
		var r2 = await sync.SyncAsync(Manifest("0.1.0", ("mod", "mayhem-0.1.0.jar", mod), ("dependency", "api.jar", api)), mods);
		Require(r2.Downloaded.Count == 0 && r2.UpToDate.Count == 2, "second run is a no-op");

		byte[] mod2 = Encoding.UTF8.GetBytes("mod v2");
		var http2 = Fake(new() { ["https://h/mayhem-0.2.0.jar"] = mod2, ["https://h/api.jar"] = api });
		var r3 = await new ModSync(http2).SyncAsync(Manifest("0.2.0", ("mod", "mayhem-0.2.0.jar", mod2), ("dependency", "api.jar", api)), mods);
		Require(r3.Removed.SequenceEqual(["mayhem-0.1.0.jar"]), "old own mod removed: " + string.Join(",", r3.Removed));
		Require(File.Exists(Path.Combine(mods, "user-mod.jar")), "user mod untouched");
		Require(!Directory.EnumerateFiles(mods, "*.part").Any(), "no leftovers");
	}

	public static async Task SyncAtomicOnFailure()
	{
		string mods = TempDir();
		byte[] mod = Encoding.UTF8.GetBytes("mod v1");
		await new ModSync(Fake(new() { ["https://h/mayhem.jar"] = mod })).SyncAsync(Manifest("0.1.0", ("mod", "mayhem.jar", mod)), mods);
		byte[] good = Encoding.UTF8.GetBytes("new mod");
		byte[] api = Encoding.UTF8.GetBytes("api");
		// mayhem.jar는 정상, api.jar는 서버가 다른 바이트를 준다(해시 불일치)
		var http = Fake(new() { ["https://h/mayhem.jar"] = good, ["https://h/api.jar"] = Encoding.UTF8.GetBytes("evil") });
		var manifest = Manifest("0.1.0", ("mod", "mayhem.jar", good), ("dependency", "api.jar", api));
		Require(await ThrowsAsync(() => new ModSync(http).SyncAsync(manifest, mods)), "mismatch throws");
		Require(File.ReadAllBytes(Path.Combine(mods, "mayhem.jar")).SequenceEqual(mod), "old mod kept (nothing replaced)");
		Require(!File.Exists(Path.Combine(mods, "api.jar")) && !Directory.EnumerateFiles(mods, "*.part").Any(), "no partial files");
	}

	public static async Task RedirectToHttpRejected()
	{
		byte[] mod = Encoding.UTF8.GetBytes("mod");
		var http = new HttpClient(new FakeHandler(new() { ["https://h/mayhem.jar"] = mod }, finalUri: "http://evil/mayhem.jar"));
		Require(await ThrowsAsync(() => new ModSync(http).SyncAsync(Manifest("0.1.0", ("mod", "mayhem.jar", mod)), TempDir())), "rejected");
	}

	public static Task ProfileUpsert()
	{
		string dir = TempDir();
		string path = Path.Combine(dir, "launcher_profiles.json");
		File.WriteAllText(path, """{"profiles":{"abc":{"name":"Vanilla","type":"latest-release"}},"settings":{"keep":true},"version":3}""");
		OfficialLauncher.UpsertProfile(path, "Mayhem", "fabric-loader-0.20.1-26.4", "C:\\games\\mayhem", "-Xmx4G", DateTime.UtcNow);
		OfficialLauncher.UpsertProfile(path, "Mayhem", "fabric-loader-0.20.2-26.4", "C:\\games\\mayhem", "-Xmx4G", DateTime.UtcNow);
		var root = JsonNode.Parse(File.ReadAllText(path))!;
		Require(root["profiles"]!["abc"]!["name"]!.GetValue<string>() == "Vanilla", "other profile kept");
		Require(root["settings"]!["keep"]!.GetValue<bool>(), "settings kept");
		Require(root["profiles"]!["mayhem"]!["lastVersionId"]!.GetValue<string>() == "fabric-loader-0.20.2-26.4", "updated");
		Require(File.Exists(path + ".mayhem-backup"), "backup written");
		return Task.CompletedTask;
	}

	public static Task DefaultLanguage()
	{
		string dir = Path.Combine(TempDir(), "game");
		Require(OfficialLauncher.EnsureDefaultLanguage(dir, "ko_kr"), "created for a new game folder");
		Require(File.ReadAllText(Path.Combine(dir, "options.txt")) == "lang:ko_kr\n", "lang line");
		File.WriteAllText(Path.Combine(dir, "options.txt"), "lang:en_us\nfov:0.5\n");
		Require(!OfficialLauncher.EnsureDefaultLanguage(dir, "ko_kr"), "existing options kept");
		Require(File.ReadAllText(Path.Combine(dir, "options.txt")) == "lang:en_us\nfov:0.5\n", "user language untouched");
		return Task.CompletedTask;
	}

	public static Task Eula()
	{
		string dir = TempDir();
		Require(!ServerInstall.EulaAccepted(dir), "not accepted by default");
		ServerInstall.AcceptEula(dir, DateTime.UtcNow);
		Require(ServerInstall.EulaAccepted(dir), "accepted after request");
		return Task.CompletedTask;
	}

	public static Task JavaInspect()
	{
		string home = TempDir();
		Directory.CreateDirectory(Path.Combine(home, "bin"));
		File.WriteAllText(Path.Combine(home, "bin", "java.exe"), "");
		File.WriteAllText(Path.Combine(home, "release"), "IMPLEMENTOR=\"x\"\nJAVA_VERSION=\"25.0.1\"\n");
		var java = JavaFinder.Inspect(Path.Combine(home, "bin", "java.exe"));
		Require(java is { Major: 25 }, "major 25 from release file");
		return Task.CompletedTask;
	}

	public static async Task Online(string modJar, string apiJar)
	{
		using var http = new HttpClient { Timeout = TimeSpan.FromMinutes(5) };
		http.DefaultRequestHeaders.UserAgent.ParseAdd("MayhemLauncherTests/0.1");
		string minecraftDir = TempDir();
		string id = await FabricMeta.InstallClientVersionAsync(http, minecraftDir, "26.4", "0.20.1");
		Require(id == "fabric-loader-0.20.1-26.4" && File.Exists(Path.Combine(minecraftDir, "versions", id, id + ".json")), "client version " + id);

		string serverDir = TempDir();
		string installer = await FabricMeta.LatestStableInstallerAsync(http);
		await using (var jar = await http.GetStreamAsync(FabricMeta.ServerJarUrl("26.4", "0.20.1", installer)))
		await using (var file = File.Create(Path.Combine(serverDir, ServerInstall.LaunchJar)))
		{
			await jar.CopyToAsync(file);
		}
		Directory.CreateDirectory(Path.Combine(serverDir, "mods"));
		File.Copy(modJar, Path.Combine(serverDir, "mods", Path.GetFileName(modJar)));
		File.Copy(apiJar, Path.Combine(serverDir, "mods", Path.GetFileName(apiJar)));
		var java = JavaFinder.FindBest() ?? throw new Exception("no Java 25+");
		Console.WriteLine($"  java {java.Major}: {java.Executable}");
		var output = new System.Collections.Concurrent.ConcurrentQueue<string>();
		using var server = new ServerProcess(java.Executable, serverDir, 2048);
		var exited = new TaskCompletionSource<int>();
		server.Output += output.Enqueue;
		server.Exited += code => exited.TrySetResult(code);
		server.Start();
		var finished = await Task.WhenAny(exited.Task, Task.Delay(TimeSpan.FromMinutes(4)));
		if (finished != exited.Task)
		{
			await server.StopAsync(TimeSpan.FromSeconds(10));
			throw new Exception("server did not stop by itself");
		}
		string log = string.Join("\n", output);
		Require(log.Contains("mayhem"), "mayhem mod listed in the server log");
		Require(log.Contains("EULA"), "server stopped at the EULA check");
		Require(!ServerInstall.EulaAccepted(serverDir), "launcher did not accept the EULA");
		Console.WriteLine("  " + string.Join("\n  ", output.Where(l => l.Contains("Loading") || l.Contains("EULA") || l.Contains("mayhem")).Take(6)));
	}

	public static async Task Release(string url, string? previousUrl)
	{
		using var http = new HttpClient { Timeout = TimeSpan.FromMinutes(5) };
		http.DefaultRequestHeaders.UserAgent.ParseAdd("MayhemLauncherTests/0.1");
		var manifest = await ManifestSource.LoadAsync(http, url);
		string mods = TempDir();
		if (previousUrl is not null)
		{
			var previous = await ManifestSource.LoadAsync(http, previousUrl);
			await new ModSync(http).SyncAsync(previous, mods);
			var update = await new ModSync(http).SyncAsync(manifest, mods);
			Console.WriteLine($"  {previous.Version} -> {manifest.Version}: downloaded [{string.Join(", ", update.Downloaded)}], "
					+ $"kept [{string.Join(", ", update.UpToDate)}], removed [{string.Join(", ", update.Removed)}]");
			Require(update.Removed.SequenceEqual([previous.ModFile.Name]) && !File.Exists(Path.Combine(mods, previous.ModFile.Name)),
					"old mod removed");
			Require(update.Downloaded.SequenceEqual([manifest.ModFile.Name]), "only the new mod downloaded");
			mods = TempDir();
		}
		var first = await new ModSync(http).SyncAsync(manifest, mods);
		var second = await new ModSync(http).SyncAsync(manifest, mods);
		Console.WriteLine($"  {manifest.Version}: downloaded [{string.Join(", ", first.Downloaded)}], then up to date {second.UpToDate.Count}");
		Require(first.Downloaded.Count == manifest.Files.Count && second.UpToDate.Count == manifest.Files.Count, "sync");
	}

	static Manifest Manifest(string version, params (string Type, string Name, byte[] Bytes)[] files) =>
			new(1, "mayhem", version, "26.4", "0.20.1", "2026-12-11T00:00:00Z",
					files.Select(f => new ManifestFile(f.Type, f.Name, "https://h/" + f.Name,
							Convert.ToHexStringLower(SHA256.HashData(f.Bytes)), f.Bytes.Length, true)).ToList());

	static string LauncherExamplePath() => Path.Combine(Path.GetDirectoryName(ExamplePath())!, "launcher.example.json");

	public static Task LauncherManifestRules()
	{
		string json = File.ReadAllText(LauncherExamplePath());
		var (manifest, errors) = LauncherUpdate.Parse(json);
		Require(manifest is not null && errors.Count == 0, "example valid: " + string.Join(", ", errors));
		foreach (var (from, to) in new[] { ("Mayhem-Launcher.exe\"", "..\\\\x.exe\""), ("https://github.com/LuMero", "http://github.com/LuMero"),
				("\"server\"", "\"client\""), ("\"1.1.0\"", "\"1.1\"") })
		{
			Require(LauncherUpdate.Parse(json.Replace(from, to)).Manifest is null, "rejected: " + to);
		}
		return Task.CompletedTask;
	}

	static (HttpClient Http, byte[] Exe) LauncherRelease(string version, byte[] exe, string? sha = null)
	{
		string json = $$"""
				{"schemaVersion":1,"version":"{{version}}","releasedAt":"2026-12-11T00:00:00Z","files":[
				{"type":"client","name":"Mayhem-Launcher.exe","url":"https://h/Mayhem-Launcher.exe","sha256":"{{sha ?? Convert.ToHexStringLower(SHA256.HashData(exe))}}","size":{{exe.Length}}}]}
				""";
		return (Fake(new() { ["https://h/launcher.json"] = Encoding.UTF8.GetBytes(json), ["https://h/Mayhem-Launcher.exe"] = exe }), exe);
	}

	public static async Task LauncherSelfUpdate()
	{
		var (http, exe) = LauncherRelease("1.2.0", Encoding.UTF8.GetBytes("new launcher"));
		Require(await LauncherUpdate.CheckAsync(http, "https://h/launcher.json", "client", new Version(1, 2, 0)) is null, "same version: none");
		Require(await LauncherUpdate.CheckAsync(http, "https://h/launcher.json", "server", new Version(1, 0, 0)) is null, "no server file: none");
		var found = await LauncherUpdate.CheckAsync(http, "https://h/launcher.json", "client", new Version(1, 1, 0));
		Require(found is { Version.Minor: 2 }, "newer found");
		string path = Path.Combine(TempDir(), "Renamed.exe");
		File.WriteAllText(path, "old launcher");
		await LauncherUpdate.ApplyAsync(http, found!.Value.File, path);
		Require(File.ReadAllBytes(path).SequenceEqual(exe), "replaced under the same name");
		Require(File.ReadAllText(path + ".old") == "old launcher" && !File.Exists(path + ".new"), "old kept until cleanup");
		await LauncherUpdate.CleanupAsync(path);
		Require(!File.Exists(path + ".old"), "cleanup removes .old");
		Require(LauncherUpdate.UpdatableExePath(@"C:\dev\bin\App.dll", @"C:\dev\bin\App.exe") is null, "dev build skipped");
		Require(LauncherUpdate.UpdatableExePath("", @"C:\Games\App.exe") is not null, "bundled single file");
		Require(LauncherUpdate.UpdatableExePath(@"C:\Temp\.net\App\x\App.dll", @"C:\Games\App.exe") is not null, "extracted single file");
		Require(LauncherUpdate.UpdatableExePath(@"C:\dev\App.dll", @"C:\Program Files\dotnet\dotnet.exe") is null, "dotnet host skipped");
	}

	public static async Task LauncherUpdateMismatch()
	{
		var (http, _) = LauncherRelease("2.0.0", Encoding.UTF8.GetBytes("tampered"), new string('a', 64));
		var found = await LauncherUpdate.CheckAsync(http, "https://h/launcher.json", "client", new Version(1, 0, 0));
		string path = Path.Combine(TempDir(), "Mayhem-Launcher.exe");
		File.WriteAllText(path, "old launcher");
		Require(await ThrowsAsync(() => LauncherUpdate.ApplyAsync(http, found!.Value.File, path)), "mismatch throws");
		Require(File.ReadAllText(path) == "old launcher" && !File.Exists(path + ".new") && !File.Exists(path + ".old"), "untouched");
	}

	public static Task WorldReset()
	{
		string dir = TempDir();
		File.WriteAllText(Path.Combine(dir, "server.properties"), "#Minecraft server properties\nlevel-name=arena\nlevel-seed=123\nmotd=hi\n");
		Directory.CreateDirectory(Path.Combine(dir, "arena", "region"));
		File.WriteAllText(Path.Combine(dir, "arena", "level.dat"), "old");
		var now = new DateTime(2026, 12, 12, 10, 20, 30);
		var first = ServerWorld.Reset(dir, "my-seed", now);
		Require(first.LevelName == "arena" && first.Seed == "my-seed", "level name and seed");
		Require(!Directory.Exists(Path.Combine(dir, "arena")), "world moved away");
		Require(File.ReadAllText(Path.Combine(dir, "arena-backup-20261212-102030", "level.dat")) == "old", "backup kept");
		string props = File.ReadAllText(Path.Combine(dir, "server.properties"));
		Require(props.Contains("level-seed=my-seed") && !props.Contains("level-seed=123") && props.Contains("motd=hi"), "only seed line changed");
		Directory.CreateDirectory(Path.Combine(dir, "arena"));
		var second = ServerWorld.Reset(dir, "", now);
		Require(second.BackupPath!.EndsWith("-2") && ServerWorld.IsValidSeed(second.Seed) && second.Seed != "my-seed", "random seed, unique backup");
		Require(ServerWorld.Reset(TempDir(), "1", now) is { BackupPath: null, LevelName: "world" }, "no world yet: only seed");
		Require(Throws(() => ServerWorld.Reset(dir, "bad seed!", now)), "bad seed rejected");
		File.WriteAllText(Path.Combine(dir, "server.properties"), "level-name=../escape\n");
		Require(Throws(() => ServerWorld.Reset(dir, "1", now)), "path in level-name rejected");
		return Task.CompletedTask;
	}

	public static Task ServerPortProperty()
	{
		string dir = TempDir();
		string path = Path.Combine(dir, "server.properties");
		Require(ServerPort.Read(dir) == 25565, "default without a file");
		ServerPort.Write(dir, 25565);
		Require(!File.Exists(path), "default port does not create a file");
		File.WriteAllText(path, "#Minecraft server properties\nserver-port=25565\nquery.port=25565\nmotd=hi\n");
		ServerPort.Write(dir, 30000);
		string props = File.ReadAllText(path);
		Require(ServerPort.Read(dir) == 30000 && props.Contains("server-port=30000") && props.Contains("query.port=25565")
				&& props.Contains("motd=hi"), "only the port line changed");
		File.WriteAllText(path, "server-port=abc\n");
		Require(ServerPort.Read(dir) == 25565, "bad value reads as default");
		Require(ServerPort.TryParse("1", out _) && ServerPort.TryParse("65535", out _), "range ends");
		foreach (string bad in new[] { "", "0", "65536", "-1", "+5", " 25565", "25565\nop=1" })
		{
			Require(!ServerPort.TryParse(bad, out _), "rejected: " + bad);
		}
		var listener = new System.Net.Sockets.TcpListener(IPAddress.Loopback, 0);
		listener.Start();
		int used = ((IPEndPoint)listener.LocalEndpoint).Port;
		Require(ServerPort.InUse(used), "used port detected");
		listener.Stop();
		Require(!ServerPort.InUse(used), "freed port");
		int random = ServerPort.Random();
		Require(random is >= 1024 and <= 65535 && !ServerPort.InUse(random), "random port is free: " + random);
		return Task.CompletedTask;
	}

	sealed class Recorder : IProgress<double>
	{
		public readonly List<double> Values = [];
		public void Report(double value) => Values.Add(value);
	}

	public static async Task SyncProgress()
	{
		string mods = TempDir();
		byte[] mod = new byte[200_000];
		byte[] api = new byte[100_000];
		var http = Fake(new() { ["https://h/mayhem.jar"] = mod, ["https://h/api.jar"] = api });
		var manifest = Manifest("0.1.0", ("mod", "mayhem.jar", mod), ("dependency", "api.jar", api));
		var first = new Recorder();
		await new ModSync(http, null, first).SyncAsync(manifest, mods);
		Require(first.Values.Count > 2 && first.Values.SequenceEqual(first.Values.Order()) && first.Values[^1] == 1, "rises to 1");
		var second = new Recorder();
		await new ModSync(http, null, second).SyncAsync(manifest, mods);
		Require(second.Values[^1] == 1, "up to date also ends at 1");
	}

	public static async Task History()
	{
		var korea = TimeZoneInfo.CreateCustomTimeZone("KST", TimeSpan.FromHours(9), "KST", "KST");
		Require(ReleaseHistory.LocalDate("2026-12-15T17:41:29Z", korea) == "2026.12.16", "UTC evening is the next day in Korea");
		Require(ReleaseHistory.LocalDate(null) == "" && ReleaseHistory.LocalDate("soon") == "", "unreadable date is empty");
		const string json = """
			[{"tag_name":"v0.3.0","draft":true,"published_at":null,"body":"draft"},
			{"tag_name":"v0.2.0","draft":false,"published_at":"2026-12-15T01:00:00Z","body":"0.2.0\r\n\r\n**전투**\r\n- 첫째 **강조**\r\n  - 둘째"},
			{"tag_name":"v0.1.0","draft":false,"published_at":"2026-12-10T01:00:00Z","body":null}]
			""";
		var notes = await ReleaseHistory.LoadAsync(Fake(new() { ["https://h/releases"] = Encoding.UTF8.GetBytes(json) }), "https://h/releases");
		Require(notes.Select(n => n.Version).SequenceEqual(["0.2.0", "0.1.0"]), "drafts skipped, newest first");
		Require(notes[0].Lines.SequenceEqual([new NoteLine("전투", false), new NoteLine("첫째 강조", true), new NoteLine("둘째", true)]), "note lines");
		Require(notes[1].Lines.Count == 0, "empty body");
		Require(Throws(() => ReleaseHistory.Parse("{}")), "not a list");
	}

	static HttpClient Fake(Dictionary<string, byte[]> responses) => new(new FakeHandler(responses));

	static string TempDir()
	{
		string dir = Path.Combine(Path.GetTempPath(), "mayhem-launcher-tests", Guid.NewGuid().ToString("N"));
		Directory.CreateDirectory(dir);
		return dir;
	}

	static bool Throws(Action action)
	{
		try
		{
			action();
			return false;
		}
		catch (InvalidOperationException)
		{
			return true;
		}
	}

	static async Task<bool> ThrowsAsync(Func<Task> action)
	{
		try
		{
			await action();
			return false;
		}
		catch (InvalidOperationException)
		{
			return true;
		}
	}
}

sealed class FakeHandler(Dictionary<string, byte[]> responses, string? finalUri = null) : HttpMessageHandler
{
	protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
	{
		if (!responses.TryGetValue(request.RequestUri!.ToString(), out var body))
		{
			return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound) { RequestMessage = request });
		}
		if (finalUri is not null)
		{
			request.RequestUri = new Uri(finalUri);
		}
		return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new ByteArrayContent(body), RequestMessage = request });
	}
}
