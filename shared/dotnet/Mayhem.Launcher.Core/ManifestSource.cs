namespace Mayhem.Launcher.Core;

/// <summary>매니페스트 읽기: https URL 또는 로컬 파일(개발·시험용). 1 MiB 넘으면 거부.</summary>
public static class ManifestSource
{
	public const int MaxBytes = 1024 * 1024;

	public static async Task<Manifest> LoadAsync(HttpClient http, string location, CancellationToken ct = default)
	{
		string json;
		if (ManifestValidator.IsHttps(location))
		{
			using var response = await http.GetAsync(location, HttpCompletionOption.ResponseHeadersRead, ct);
			response.EnsureSuccessStatusCode();
			if (response.Content.Headers.ContentLength > MaxBytes)
			{
				throw new InvalidOperationException("manifest is too large");
			}
			json = await response.Content.ReadAsStringAsync(ct);
		}
		else if (File.Exists(location))
		{
			if (new FileInfo(location).Length > MaxBytes)
			{
				throw new InvalidOperationException("manifest is too large");
			}
			json = await File.ReadAllTextAsync(location, ct);
		}
		else
		{
			throw new InvalidOperationException("매니페스트 위치는 https:// 주소 또는 있는 파일 경로여야 합니다: " + location);
		}
		if (json.Length > MaxBytes)
		{
			throw new InvalidOperationException("manifest is too large");
		}
		var (manifest, errors) = ManifestValidator.Parse(json);
		if (manifest is null)
		{
			throw new InvalidOperationException("매니페스트 규칙 위반:\n" + string.Join("\n", errors));
		}
		return manifest;
	}
}
