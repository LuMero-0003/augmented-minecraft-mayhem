using System.Security.Cryptography;
using System.Text.RegularExpressions;

namespace Mayhem.Launcher.Core;

/// <summary>
/// 서버 월드 초기화: 지금 월드 폴더(server.properties의 level-name, 기본 world)를 지우지 않고
/// <c>&lt;이름&gt;-backup-yyyyMMdd-HHmmss</c>로 옮기고, level-seed를 정한 값(비우면 무작위)으로 바꾼다.
/// 서버가 멈춰 있을 때만 호출한다. 다음 시작 때 서버가 새 월드를 만든다.
/// </summary>
public static partial class ServerWorld
{
	public const string PropertiesFile = "server.properties";
	public const string DefaultLevelName = "world";

	/// <summary>server.properties는 ISO-8859-1·역슬래시 이스케이프 규칙이라, 이스케이프가 필요 없는 문자만 시드로 받는다.</summary>
	[GeneratedRegex("^-?[A-Za-z0-9_.-]{1,64}$")]
	private static partial Regex SeedPattern();

	[GeneratedRegex("^[A-Za-z0-9_. -]{1,64}$")]
	private static partial Regex LevelNamePattern();

	public sealed record ResetResult(string LevelName, string? BackupPath, string Seed);

	public static bool IsValidSeed(string seed) => SeedPattern().IsMatch(seed);

	/// <summary>level-name 값(없으면 world). 경로 문자가 들어 있으면 거부한다.</summary>
	public static string LevelName(string serverDir)
	{
		string name = ReadProperty(serverDir, "level-name") ?? DefaultLevelName;
		if (name.Length == 0)
		{
			name = DefaultLevelName;
		}
		if (!LevelNamePattern().IsMatch(name) || name.Trim('.').Length == 0)
		{
			throw new InvalidOperationException($"level-name '{name}'은 폴더 이름으로 쓸 수 없습니다.");
		}
		return name;
	}

	public static string RandomSeed() => RandomNumberGenerator.GetInt32(int.MinValue, int.MaxValue).ToString()
			+ RandomNumberGenerator.GetInt32(0, 100000).ToString("D5");

	public static ResetResult Reset(string serverDir, string? seed, DateTime now)
	{
		seed = string.IsNullOrWhiteSpace(seed) ? RandomSeed() : seed.Trim();
		if (!IsValidSeed(seed))
		{
			throw new InvalidOperationException("시드는 영문·숫자·_ . - 만 쓸 수 있습니다(최대 64자).");
		}
		string level = LevelName(serverDir);
		string world = Path.Combine(serverDir, level);
		string? backup = null;
		if (Directory.Exists(world))
		{
			backup = Path.Combine(serverDir, $"{level}-backup-{now:yyyyMMdd-HHmmss}");
			for (int i = 2; Directory.Exists(backup); i++)
			{
				backup = Path.Combine(serverDir, $"{level}-backup-{now:yyyyMMdd-HHmmss}-{i}");
			}
			Directory.Move(world, backup);
		}
		WriteProperty(serverDir, "level-seed", seed);
		return new ResetResult(level, backup, seed);
	}

	internal static string? ReadProperty(string serverDir, string key)
	{
		string path = Path.Combine(serverDir, PropertiesFile);
		if (!File.Exists(path))
		{
			return null;
		}
		foreach (string line in File.ReadLines(path))
		{
			if (TrySplit(line, out string k, out string v) && k == key)
			{
				return v;
			}
		}
		return null;
	}

	/// <summary>그 키의 줄만 바꾸고(없으면 덧붙임) 나머지 줄은 그대로 둔다.</summary>
	internal static void WriteProperty(string serverDir, string key, string value)
	{
		string path = Path.Combine(serverDir, PropertiesFile);
		var lines = File.Exists(path) ? File.ReadAllLines(path).ToList() : [];
		int index = lines.FindIndex(l => TrySplit(l, out string k, out _) && k == key);
		string entry = $"{key}={value}";
		if (index >= 0)
		{
			lines[index] = entry;
		}
		else
		{
			lines.Add(entry);
		}
		AtomicFile.WriteAllText(path, string.Join("\n", lines) + "\n");
	}

	static bool TrySplit(string line, out string key, out string value)
	{
		key = value = "";
		string trimmed = line.TrimStart();
		if (trimmed.Length == 0 || trimmed[0] is '#' or '!')
		{
			return false;
		}
		int eq = trimmed.IndexOfAny(['=', ':']);
		if (eq < 0)
		{
			return false;
		}
		key = trimmed[..eq].Trim();
		value = trimmed[(eq + 1)..].Trim();
		return true;
	}
}
