namespace Mayhem.Launcher.Core;

/// <summary>
/// 서버 폴더 준비: Fabric 서버 실행 JAR + 매니페스트의 모드들. EULA는 사용자가 화면에서 동의했을 때만 <see cref="AcceptEula"/>로 쓴다.
/// </summary>
public static class ServerInstall
{
	public const string LaunchJar = "fabric-server-launch.jar";

	public static async Task InstallAsync(HttpClient http, Manifest manifest, string serverDir, Action<string>? log,
			CancellationToken ct = default)
	{
		Directory.CreateDirectory(serverDir);
		string installer = await FabricMeta.LatestStableInstallerAsync(http, ct);
		string url = FabricMeta.ServerJarUrl(manifest.Minecraft, manifest.FabricLoader, installer);
		log?.Invoke($"Fabric 서버 실행 파일 받는 중 (Minecraft {manifest.Minecraft}, Loader {manifest.FabricLoader}, 설치기 {installer})");
		string target = Path.Combine(serverDir, LaunchJar);
		string part = target + ".part";
		try
		{
			await using (var input = await http.GetStreamAsync(url, ct))
			await using (var output = File.Create(part))
			{
				await input.CopyToAsync(output, ct);
			}
			File.Move(part, target, overwrite: true);
		}
		catch
		{
			File.Delete(part);
			throw;
		}
		var result = await new ModSync(http, log).SyncAsync(manifest, Path.Combine(serverDir, "mods"), ct);
		log?.Invoke($"모드: 새로 받음 {result.Downloaded.Count}, 최신 {result.UpToDate.Count}, 정리 {result.Removed.Count}");
	}

	public static bool EulaAccepted(string serverDir)
	{
		string path = Path.Combine(serverDir, "eula.txt");
		return File.Exists(path) && File.ReadLines(path).Any(l => l.Trim().Equals("eula=true", StringComparison.OrdinalIgnoreCase));
	}

	/// <summary>사용자가 화면에서 EULA 동의를 직접 선택했을 때만 호출한다.</summary>
	public static void AcceptEula(string serverDir, DateTime now)
	{
		Directory.CreateDirectory(serverDir);
		AtomicFile.WriteAllText(Path.Combine(serverDir, "eula.txt"),
				$"# Accepted by the user in the Mayhem server launcher at {now:u}\n# https://aka.ms/MinecraftEULA\neula=true\n");
	}
}
