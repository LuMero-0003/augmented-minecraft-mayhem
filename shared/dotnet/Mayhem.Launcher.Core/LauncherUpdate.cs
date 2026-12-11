using System.Reflection;
using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;

namespace Mayhem.Launcher.Core;

/// <summary>런처 자기 업데이트 매니페스트(launcher.json, shared/README.md §5).</summary>
public sealed record LauncherManifest(
	[property: JsonPropertyName("schemaVersion")] int SchemaVersion,
	[property: JsonPropertyName("version")] string Version,
	[property: JsonPropertyName("releasedAt")] string ReleasedAt,
	[property: JsonPropertyName("files")] IReadOnlyList<LauncherFile> Files);

public sealed record LauncherFile(
	[property: JsonPropertyName("type")] string Type,
	[property: JsonPropertyName("name")] string Name,
	[property: JsonPropertyName("url")] string Url,
	[property: JsonPropertyName("sha256")] string Sha256,
	[property: JsonPropertyName("size")] long Size);

/// <summary>
/// 런처 자기 업데이트. 새 EXE를 같은 폴더의 <c>.new</c>로 받아 크기·SHA-256을 확인한 뒤에만,
/// 실행 중인 EXE를 <c>.old</c>로 비켜 두고(Windows는 실행 중 파일의 이름 변경을 허용) 새 파일을 원래 이름으로 옮긴다.
/// 교체에 실패하면 원래 EXE를 되돌린다. <c>.old</c>는 다음 실행 때 <see cref="Cleanup"/>이 지운다.
/// </summary>
public static partial class LauncherUpdate
{
	public const string DefaultUrl = "https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/latest/download/launcher.json";
	public const string ReleasesPage = "https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/latest";
	public const int SchemaVersion = 1;

	static readonly HashSet<string> TopKeys = ["schemaVersion", "version", "releasedAt", "files"];
	static readonly HashSet<string> FileKeys = ["type", "name", "url", "sha256", "size"];

	[GeneratedRegex(@"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$")] private static partial Regex VersionRe();
	[GeneratedRegex(@"^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$")] private static partial Regex TimeRe();
	[GeneratedRegex(@"^[A-Za-z0-9][A-Za-z0-9._-]{0,127}\.exe$")] private static partial Regex NameRe();
	[GeneratedRegex(@"^[0-9a-f]{64}$")] private static partial Regex ShaRe();

	/// <summary>지금 실행 중인 런처 버전(Directory.Build.props의 Version).</summary>
	public static Version CurrentVersion(Assembly assembly)
	{
		var v = assembly.GetName().Version ?? new Version(0, 0, 0);
		return new Version(v.Major, v.Minor, Math.Max(0, v.Build));
	}

	/// <summary>
	/// 단일 EXE로 게시된 경우에만 자기 업데이트한다(dotnet run·디버그 빌드는 건너뜀).
	/// 단일 EXE는 어셈블리 위치가 비어 있거나(묶음에서 바로 로드), 전체 자동 추출이면 임시 추출 폴더라 EXE 폴더와 다르다.
	/// 개발 빌드는 DLL이 EXE 옆에 있다.
	/// </summary>
	public static string? UpdatableExePath(Assembly assembly) => UpdatableExePath(assembly.Location, Environment.ProcessPath);

	public static string? UpdatableExePath(string assemblyLocation, string? processPath)
	{
		if (processPath is null || !processPath.EndsWith(".exe", StringComparison.OrdinalIgnoreCase)
				|| Path.GetFileName(processPath).Equals("dotnet.exe", StringComparison.OrdinalIgnoreCase))
		{
			return null;
		}
		bool singleFile = string.IsNullOrEmpty(assemblyLocation) || !string.Equals(
				Path.GetDirectoryName(Path.GetFullPath(assemblyLocation)), Path.GetDirectoryName(Path.GetFullPath(processPath)),
				StringComparison.OrdinalIgnoreCase);
		return singleFile ? processPath : null;
	}

	public static (LauncherManifest? Manifest, IReadOnlyList<string> Errors) Parse(string json)
	{
		JsonElement root;
		try
		{
			root = JsonDocument.Parse(json).RootElement;
		}
		catch (JsonException e)
		{
			return (null, [$"invalid JSON: {e.Message}"]);
		}
		var errors = Validate(root);
		return errors.Count > 0 ? (null, errors) : (root.Deserialize<LauncherManifest>(), errors);
	}

	public static List<string> Validate(JsonElement root)
	{
		if (root.ValueKind != JsonValueKind.Object)
		{
			return ["launcher manifest must be a JSON object"];
		}
		var errors = new List<string>();
		var keys = root.EnumerateObject().Select(p => p.Name).ToHashSet();
		errors.AddRange(keys.Except(TopKeys).Order().Select(k => $"unknown field: {k}"));
		errors.AddRange(TopKeys.Except(keys).Order().Select(k => $"missing field: {k}"));
		if (!(root.TryGetProperty("schemaVersion", out var sv) && sv.ValueKind == JsonValueKind.Number
				&& sv.TryGetInt32(out int s) && s == SchemaVersion))
		{
			errors.Add($"schemaVersion must be {SchemaVersion}");
		}
		if (!Matches(root, "version", VersionRe()))
		{
			errors.Add("version must be MAJOR.MINOR.PATCH");
		}
		if (!Matches(root, "releasedAt", TimeRe()))
		{
			errors.Add("releasedAt must be YYYY-MM-DDTHH:MM:SSZ");
		}
		if (!root.TryGetProperty("files", out var files) || files.ValueKind != JsonValueKind.Array
				|| files.GetArrayLength() is < 1 or > 2)
		{
			errors.Add("files must be a list of 1-2 entries");
			return errors;
		}
		var types = new HashSet<string>();
		int index = 0;
		foreach (var entry in files.EnumerateArray())
		{
			string where = $"files[{index++}]";
			if (entry.ValueKind != JsonValueKind.Object)
			{
				errors.Add($"{where} must be an object");
				continue;
			}
			var entryKeys = entry.EnumerateObject().Select(p => p.Name).ToHashSet();
			errors.AddRange(entryKeys.Except(FileKeys).Order().Select(k => $"{where}: unknown field {k}"));
			errors.AddRange(FileKeys.Except(entryKeys).Order().Select(k => $"{where}: missing field {k}"));
			string? type = Str(entry, "type");
			if (type is not ("client" or "server"))
			{
				errors.Add($"{where}: type must be 'client' or 'server'");
			}
			else if (!types.Add(type))
			{
				errors.Add($"{where}: duplicate type {type}");
			}
			if (Str(entry, "name") is not { } name || !NameRe().IsMatch(name) || name.Contains(".."))
			{
				errors.Add($"{where}: name must be a plain .exe file name");
			}
			if (!ManifestValidator.IsHttps(Str(entry, "url")))
			{
				errors.Add($"{where}: url must be https:// without spaces");
			}
			if (Str(entry, "sha256") is not { } sha || !ShaRe().IsMatch(sha))
			{
				errors.Add($"{where}: sha256 must be 64 lowercase hex characters");
			}
			if (!(entry.TryGetProperty("size", out var size) && size.ValueKind == JsonValueKind.Number
					&& size.TryGetInt64(out long n) && n is > 0 and <= ManifestValidator.MaxSize))
			{
				errors.Add($"{where}: size must be an integer between 1 and {ManifestValidator.MaxSize}");
			}
		}
		return errors;
	}

	static string? Str(JsonElement e, string key) =>
			e.TryGetProperty(key, out var v) && v.ValueKind == JsonValueKind.String ? v.GetString() : null;

	static bool Matches(JsonElement e, string key, Regex re) => Str(e, key) is { } s && re.IsMatch(s);

	/// <summary>launcher.json을 읽어 이 종류(client/server)의 더 새 버전이 있으면 그 파일, 없으면 null.</summary>
	public static async Task<(LauncherFile File, Version Version)?> CheckAsync(HttpClient http, string url, string type,
			Version current, CancellationToken ct = default)
	{
		if (!ManifestValidator.IsHttps(url))
		{
			throw new InvalidOperationException("launcher manifest url must be https");
		}
		using var response = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct);
		response.EnsureSuccessStatusCode();
		if (response.Content.Headers.ContentLength > ManifestSource.MaxBytes)
		{
			throw new InvalidOperationException("launcher manifest is too large");
		}
		string json = await response.Content.ReadAsStringAsync(ct);
		if (json.Length > ManifestSource.MaxBytes)
		{
			throw new InvalidOperationException("launcher manifest is too large");
		}
		var (manifest, errors) = Parse(json);
		if (manifest is null)
		{
			throw new InvalidOperationException("런처 매니페스트 규칙 위반:\n" + string.Join("\n", errors));
		}
		var latest = Version.Parse(manifest.Version);
		var file = manifest.Files.FirstOrDefault(f => f.Type == type);
		return file is not null && latest > current ? (file, latest) : null;
	}

	/// <summary>새 EXE로 교체한다. 성공하면 exePath가 새 런처이고, 호출자가 다시 실행한 뒤 종료하면 된다.</summary>
	public static async Task ApplyAsync(HttpClient http, LauncherFile file, string exePath, CancellationToken ct = default)
	{
		string newPath = exePath + ".new";
		string oldPath = exePath + ".old";
		await ModSync.DownloadVerifiedAsync(http, new ManifestFile("launcher", file.Name, file.Url, file.Sha256, file.Size, true),
				newPath, ct);
		File.Delete(oldPath);
		File.Move(exePath, oldPath);
		try
		{
			File.Move(newPath, exePath);
		}
		catch
		{
			File.Move(oldPath, exePath);
			File.Delete(newPath);
			throw;
		}
	}

	/// <summary>
	/// 지난 업데이트가 남긴 <c>.old</c>·<c>.new</c>를 지운다. 바로 전 프로세스가 아직 끝나는 중이면 잠시 기다렸다 다시 시도하고,
	/// 끝내 못 지우면 log로 알린다(다음 실행 때 다시 시도).
	/// </summary>
	public static async Task CleanupAsync(string exePath, Action<string>? log = null)
	{
		foreach (string leftover in new[] { exePath + ".old", exePath + ".new" })
		{
			for (int attempt = 0; File.Exists(leftover); attempt++)
			{
				try
				{
					File.Delete(leftover);
				}
				catch (Exception e) when (e is IOException or UnauthorizedAccessException)
				{
					if (attempt >= 10)
					{
						log?.Invoke($"이전 런처 파일을 지우지 못했습니다(다음 실행 때 다시 시도): {Path.GetFileName(leftover)} — {e.Message}");
						break;
					}
					await Task.Delay(500);
				}
			}
		}
	}
}
