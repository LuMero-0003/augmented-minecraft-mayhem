using System.Globalization;
using System.Text.Json;

namespace Mayhem.Launcher.Core;

/// <summary>업데이트 소식 한 줄. <c>Bullet</c>이면 항목, 아니면 소제목·일반 문장.</summary>
public sealed record NoteLine(string Text, bool Bullet);

/// <summary>업데이트 기록의 한 버전.</summary>
public sealed record ReleaseNote(string Version, string Date, IReadOnlyList<NoteLine> Lines);

/// <summary>업데이트 기록: 공개 GitHub Releases 목록(로그인 없이 읽음)에서 버전·날짜·설명을 읽는다.</summary>
public static class ReleaseHistory
{
	public const string DefaultUrl = "https://api.github.com/repos/LuMero-0003/augmented-minecraft-mayhem/releases?per_page=100";
	const int MaxBytes = 4 * 1024 * 1024;

	public static async Task<IReadOnlyList<ReleaseNote>> LoadAsync(HttpClient http, string url = DefaultUrl, CancellationToken ct = default)
	{
		using var response = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, ct);
		response.EnsureSuccessStatusCode();
		if (response.Content.Headers.ContentLength > MaxBytes)
		{
			throw new InvalidOperationException("업데이트 기록이 너무 큽니다.");
		}
		return Parse(await response.Content.ReadAsStringAsync(ct));
	}

	/// <summary>GitHub 응답(최신순)을 읽는다. 초안은 뺀다.</summary>
	public static IReadOnlyList<ReleaseNote> Parse(string json)
	{
		using var document = JsonDocument.Parse(json);
		if (document.RootElement.ValueKind != JsonValueKind.Array)
		{
			throw new InvalidOperationException("업데이트 기록 형식이 올바르지 않습니다.");
		}
		var notes = new List<ReleaseNote>();
		foreach (var release in document.RootElement.EnumerateArray())
		{
			string version = Text(release, "tag_name").TrimStart('v');
			if (version.Length == 0 || release.TryGetProperty("draft", out var draft) && draft.ValueKind == JsonValueKind.True)
			{
				continue;
			}
			notes.Add(new ReleaseNote(version, LocalDate(Text(release, "published_at")), Lines(Text(release, "body"), version)));
		}
		return notes;
	}

	/// <summary>설명을 줄로 나눈다: 빈 줄과 버전 제목 줄을 빼고, 마크다운 기호(-, #, **)는 지운다.</summary>
	public static IReadOnlyList<NoteLine> Lines(string? notes, string version)
	{
		var lines = new List<NoteLine>();
		foreach (string raw in (notes ?? "").Split('\n'))
		{
			string line = raw.Trim();
			bool bullet = line.StartsWith("- ") || line.StartsWith("* ");
			line = (bullet ? line[2..] : line.TrimStart('#')).Replace("**", "").Trim();
			if (line.Length > 0 && (bullet || line.TrimStart('v') != version))
			{
				lines.Add(new NoteLine(line, bullet));
			}
		}
		return lines;
	}

	/// <summary>UTC 시각(…Z)을 이 PC 시간대의 날짜(2026.12.16)로. 읽을 수 없으면 빈 문자열.</summary>
	public static string LocalDate(string? utc, TimeZoneInfo? zone = null) =>
			DateTimeOffset.TryParse(utc, CultureInfo.InvariantCulture, DateTimeStyles.AssumeUniversal, out var time)
					? TimeZoneInfo.ConvertTime(time, zone ?? TimeZoneInfo.Local).ToString("yyyy.MM.dd", CultureInfo.InvariantCulture) : "";

	static string Text(JsonElement element, string name) =>
			element.ValueKind == JsonValueKind.Object && element.TryGetProperty(name, out var value)
					&& value.ValueKind == JsonValueKind.String ? value.GetString()! : "";
}
