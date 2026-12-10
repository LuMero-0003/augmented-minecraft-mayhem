using System.Text.Json;
using System.Text.Json.Nodes;
using System.Text.RegularExpressions;

namespace Mayhem.Launcher.Core;

/// <summary>meta.fabricmc.net(2026-12-11 확인): 클라이언트 프로필 JSON, 설치기 버전, 서버 실행 JAR.</summary>
public static partial class FabricMeta
{
	public const string Base = "https://meta.fabricmc.net/v2/versions";

	[GeneratedRegex(@"^[0-9A-Za-z.\-]{1,32}$")] private static partial Regex VersionRe();
	[GeneratedRegex(@"^fabric-loader-[0-9A-Za-z.\-]{1,80}$")] private static partial Regex VersionIdRe();

	public static string ProfileJsonUrl(string minecraft, string loader) =>
			$"{Base}/loader/{Checked(minecraft)}/{Checked(loader)}/profile/json";

	public static string ServerJarUrl(string minecraft, string loader, string installer) =>
			$"{Base}/loader/{Checked(minecraft)}/{Checked(loader)}/{Checked(installer)}/server/jar";

	/// <summary>
	/// 공식 런처용 Fabric 버전을 <c>&lt;minecraftDir&gt;/versions/&lt;id&gt;/&lt;id&gt;.json</c>에 설치한다(Fabric 설치기와 같은 위치).
	/// 바닐라 26.4 본체는 공식 런처가 inheritsFrom으로 받는다. @return 버전 id(예: fabric-loader-0.20.1-26.4)
	/// </summary>
	public static async Task<string> InstallClientVersionAsync(HttpClient http, string minecraftDir, string minecraft, string loader,
			CancellationToken ct = default)
	{
		string json = await http.GetStringAsync(ProfileJsonUrl(minecraft, loader), ct);
		var node = JsonNode.Parse(json) ?? throw new InvalidOperationException("empty Fabric profile");
		string id = node["id"]?.GetValue<string>() ?? throw new InvalidOperationException("Fabric profile has no id");
		if (!VersionIdRe().IsMatch(id))
		{
			throw new InvalidOperationException("unexpected Fabric version id: " + id);
		}
		string folder = Path.Combine(minecraftDir, "versions", id);
		Directory.CreateDirectory(folder);
		AtomicFile.WriteAllText(Path.Combine(folder, id + ".json"), json);
		return id;
	}

	/// <summary>가장 최신 안정 설치기 버전.</summary>
	public static async Task<string> LatestStableInstallerAsync(HttpClient http, CancellationToken ct = default)
	{
		using var doc = JsonDocument.Parse(await http.GetStringAsync($"{Base}/installer", ct));
		foreach (var item in doc.RootElement.EnumerateArray())
		{
			if (item.GetProperty("stable").GetBoolean())
			{
				return Checked(item.GetProperty("version").GetString() ?? "");
			}
		}
		throw new InvalidOperationException("no stable Fabric installer");
	}

	static string Checked(string version) =>
			VersionRe().IsMatch(version) ? version : throw new ArgumentException("invalid version: " + version);
}
