using System.Diagnostics;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace Mayhem.Launcher.Core;

/// <summary>
/// 공식 마인크래프트 런처 연동: launcher_profiles.json에 Mayhem 프로필을 넣고 공식 런처를 연다.
/// 로그인·Java 런타임은 공식 런처가 처리한다(이 런처는 계정 정보를 다루지 않는다).
/// </summary>
public static class OfficialLauncher
{
	public const string ProfileKey = "mayhem";
	/// <summary>Microsoft Store판 공식 런처 앱 ID(Get-StartApps로 확인, 2026-12-11)</summary>
	public const string StoreAppId = "Microsoft.4297127D64EC6_8wekyb3d8bbwe!Minecraft";
	static readonly string[] ProcessNames = ["MinecraftLauncher", "Minecraft"];

	public static string DefaultMinecraftDir =>
			Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft");

	public static string ProfilesPath(string minecraftDir) => Path.Combine(minecraftDir, "launcher_profiles.json");

	/// <summary>공식 런처가 켜져 있으면 프로필 파일을 덮어쓸 수 있어서 먼저 닫아야 한다.</summary>
	public static bool IsRunning() => ProcessNames.Any(n => Process.GetProcessesByName(n).Length > 0);

	/// <summary>
	/// Mayhem 프로필을 넣거나 갱신한다. 다른 프로필·설정은 그대로 둔다. 쓰기 전에 <c>.mayhem-backup</c>으로 백업한다.
	/// </summary>
	public static void UpsertProfile(string profilesPath, string name, string versionId, string gameDir, string javaArgs, DateTime now)
	{
		JsonObject root;
		if (File.Exists(profilesPath))
		{
			root = JsonNode.Parse(File.ReadAllText(profilesPath)) as JsonObject
					?? throw new InvalidOperationException("launcher_profiles.json is not a JSON object");
			File.Copy(profilesPath, profilesPath + ".mayhem-backup", overwrite: true);
		}
		else
		{
			root = new JsonObject { ["version"] = 3 };
		}
		if (root["profiles"] is not JsonObject profiles)
		{
			profiles = new JsonObject();
			root["profiles"] = profiles;
		}
		string stamp = now.ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ss.fffZ");
		var profile = profiles[ProfileKey] as JsonObject ?? new JsonObject { ["created"] = stamp, ["icon"] = "Netherite_Block" };
		profile["name"] = name;
		profile["type"] = "custom";
		profile["lastVersionId"] = versionId;
		profile["gameDir"] = gameDir;
		profile["javaArgs"] = javaArgs;
		profile["lastUsed"] = stamp;
		profiles[ProfileKey] = profile;
		Directory.CreateDirectory(Path.GetDirectoryName(profilesPath)!);
		AtomicFile.WriteAllText(profilesPath, root.ToJsonString(new JsonSerializerOptions { WriteIndented = true }));
	}

	/// <summary>Store판이 설치돼 있으면 그것을, 없으면 예전 설치판을 연다. @return 열었으면 true</summary>
	public static bool Open()
	{
		string storePackage = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
				"Packages", StoreAppId.Split('!')[0]);
		if (Directory.Exists(storePackage))
		{
			Process.Start(new ProcessStartInfo("explorer.exe", "shell:AppsFolder\\" + StoreAppId) { UseShellExecute = false });
			return true;
		}
		string legacy = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),
				"Minecraft Launcher", "MinecraftLauncher.exe");
		if (!File.Exists(legacy))
		{
			return false;
		}
		Process.Start(new ProcessStartInfo(legacy) { UseShellExecute = true });
		return true;
	}
}
