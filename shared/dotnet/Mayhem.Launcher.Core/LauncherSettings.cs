using System.Text.Json;

namespace Mayhem.Launcher.Core;

/// <summary>런처 설정 저장: %APPDATA%\MayhemLauncher\&lt;name&gt;.json. 비밀 정보(토큰 등)는 여기에 두지 않는다.</summary>
public static class LauncherSettings
{
	static readonly JsonSerializerOptions Options = new() { WriteIndented = true };

	public static string Folder =>
			Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "MayhemLauncher");

	public static T Load<T>(string name) where T : new()
	{
		string path = Path.Combine(Folder, name + ".json");
		try
		{
			return File.Exists(path) ? JsonSerializer.Deserialize<T>(File.ReadAllText(path)) ?? new T() : new T();
		}
		catch (JsonException)
		{
			// 손상된 설정은 기본값으로 시작하고, 다음 저장 때 덮어쓴다
			return new T();
		}
	}

	public static void Save<T>(string name, T value)
	{
		Directory.CreateDirectory(Folder);
		AtomicFile.WriteAllText(Path.Combine(Folder, name + ".json"), JsonSerializer.Serialize(value, Options));
	}
}
