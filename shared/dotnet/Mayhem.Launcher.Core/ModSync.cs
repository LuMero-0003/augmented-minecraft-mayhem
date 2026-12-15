using System.Security.Cryptography;
using System.Text.Json;

namespace Mayhem.Launcher.Core;

/// <summary>
/// 매니페스트의 files를 mods 폴더에 맞춘다(shared/README.md §4).
/// 받을 파일은 모두 먼저 <c>.part</c>로 받아 크기·SHA-256을 확인한 뒤에만 교체하고, 하나라도 실패하면 아무 파일도 바꾸지 않는다.
/// 예전 파일 정리는 이 런처가 설치한 이름(상태 파일 <see cref="StateFileName"/>)만 대상으로 한다.
/// progress는 받아야 할 전체 크기 중 받은 비율(0~1)을 알린다.
/// </summary>
public sealed class ModSync(HttpClient http, Action<string>? log = null, IProgress<double>? progress = null)
{
	public const string StateFileName = ".mayhem-launcher.json";

	public sealed record Result(IReadOnlyList<string> Downloaded, IReadOnlyList<string> UpToDate, IReadOnlyList<string> Removed);

	sealed record State(List<string> Installed);

	public async Task<Result> SyncAsync(Manifest manifest, string modsDir, CancellationToken ct = default)
	{
		Directory.CreateDirectory(modsDir);
		var downloaded = new List<string>();
		var upToDate = new List<string>();
		var staged = new List<(string Part, string Target, string Name)>();
		long totalBytes = Math.Max(1, manifest.Files.Sum(f => f.Size));
		long doneBytes = 0;
		try
		{
			foreach (var file in manifest.Files)
			{
				string target = SafePath(modsDir, file.Name);
				if (File.Exists(target) && new FileInfo(target).Length == file.Size && await Sha256Async(target, ct) == file.Sha256)
				{
					upToDate.Add(file.Name);
					doneBytes += file.Size;
					progress?.Report((double)doneBytes / totalBytes);
					continue;
				}
				string part = target + ".part";
				log?.Invoke($"내려받는 중: {file.Name} ({file.Size / 1024} KB)");
				long before = doneBytes;
				await DownloadVerifiedAsync(http, file, part, ct, read => progress?.Report((double)(before + read) / totalBytes));
				doneBytes += file.Size;
				staged.Add((part, target, file.Name));
			}
		}
		catch
		{
			foreach (var s in staged)
			{
				File.Delete(s.Part);
			}
			throw;
		}
		foreach (var s in staged)
		{
			File.Move(s.Part, s.Target, overwrite: true);
			downloaded.Add(s.Name);
		}

		var removed = new List<string>();
		var current = manifest.Files.Select(f => f.Name).ToHashSet(StringComparer.OrdinalIgnoreCase);
		foreach (string old in ReadState(modsDir).Installed)
		{
			if (!current.Contains(old) && ManifestValidator.IsSafeFileName(old))
			{
				string path = SafePath(modsDir, old);
				if (File.Exists(path))
				{
					File.Delete(path);
					removed.Add(old);
				}
			}
		}
		WriteState(modsDir, new State([.. current]));
		return new Result(downloaded, upToDate, removed);
	}

	/// <summary>https만, 최종 주소도 https, 크기 초과 시 중단, 크기·해시가 맞을 때만 성공. 실패하면 임시 파일을 지운다.</summary>
	public static async Task DownloadVerifiedAsync(HttpClient http, ManifestFile file, string partPath, CancellationToken ct,
			Action<long>? received = null)
	{
		if (!ManifestValidator.IsHttps(file.Url))
		{
			throw new InvalidOperationException($"{file.Name}: url must be https");
		}
		try
		{
			using var response = await http.GetAsync(file.Url, HttpCompletionOption.ResponseHeadersRead, ct);
			response.EnsureSuccessStatusCode();
			if (response.RequestMessage?.RequestUri?.Scheme != Uri.UriSchemeHttps)
			{
				throw new InvalidOperationException($"{file.Name}: redirected to a non-https address");
			}
			await using (var input = await response.Content.ReadAsStreamAsync(ct))
			await using (var output = File.Create(partPath))
			{
				var buffer = new byte[81920];
				long total = 0;
				int read;
				while ((read = await input.ReadAsync(buffer, ct)) > 0)
				{
					total += read;
					if (total > file.Size)
					{
						throw new InvalidOperationException($"{file.Name}: larger than the manifest size {file.Size}");
					}
					await output.WriteAsync(buffer.AsMemory(0, read), ct);
					received?.Invoke(total);
				}
				if (total != file.Size)
				{
					throw new InvalidOperationException($"{file.Name}: size {total} != {file.Size}");
				}
			}
			if (await Sha256Async(partPath, ct) != file.Sha256)
			{
				throw new InvalidOperationException($"{file.Name}: sha256 mismatch");
			}
		}
		catch
		{
			File.Delete(partPath);
			throw;
		}
	}

	public static async Task<string> Sha256Async(string path, CancellationToken ct = default)
	{
		await using var stream = File.OpenRead(path);
		return Convert.ToHexStringLower(await SHA256.HashDataAsync(stream, ct));
	}

	/// <summary>폴더 안의 파일 경로. 이름이 폴더를 벗어나면 예외.</summary>
	public static string SafePath(string folder, string name)
	{
		if (!ManifestValidator.IsSafeFileName(name))
		{
			throw new InvalidOperationException($"unsafe file name: {name}");
		}
		string root = Path.GetFullPath(folder);
		string full = Path.GetFullPath(Path.Combine(root, name));
		if (!string.Equals(Path.GetDirectoryName(full), root.TrimEnd(Path.DirectorySeparatorChar), StringComparison.OrdinalIgnoreCase))
		{
			throw new InvalidOperationException($"path escapes the folder: {name}");
		}
		return full;
	}

	static State ReadState(string modsDir)
	{
		string path = Path.Combine(modsDir, StateFileName);
		try
		{
			return File.Exists(path) ? JsonSerializer.Deserialize<State>(File.ReadAllText(path)) ?? new State([]) : new State([]);
		}
		catch (JsonException)
		{
			// 손상된 상태 파일: 정리 대상을 모르므로 아무것도 지우지 않는다(다음 저장 때 새로 씀)
			return new State([]);
		}
	}

	static void WriteState(string modsDir, State state) =>
			AtomicFile.WriteAllText(Path.Combine(modsDir, StateFileName), JsonSerializer.Serialize(state));
}

/// <summary>임시 파일에 쓰고 교체(rename). 중간에 실패해도 기존 파일이 깨지지 않는다.</summary>
public static class AtomicFile
{
	public static void WriteAllText(string path, string text)
	{
		string temp = path + ".tmp";
		File.WriteAllText(temp, text);
		File.Move(temp, path, overwrite: true);
	}
}
