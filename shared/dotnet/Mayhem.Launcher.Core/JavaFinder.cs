using System.Diagnostics;
using System.Text.RegularExpressions;

namespace Mayhem.Launcher.Core;

/// <summary>설치된 JDK 찾기(서버 런처). 외부에서 받지 않는다. 26.4는 Java 25 이상이 필요하다.</summary>
public static partial class JavaFinder
{
	public const int RequiredMajor = 25;

	public sealed record Java(string Executable, int Major, string Version);

	[GeneratedRegex("JAVA_VERSION=\"([0-9]+)(?:\\.[^\"]*)?\"")] private static partial Regex ReleaseRe();
	[GeneratedRegex("version \"([0-9]+)[^\"]*\"")] private static partial Regex VersionOutputRe();

	/// <summary>JAVA_HOME, PATH, 흔한 설치 위치에서 찾은 Java 중 버전이 가장 높은 것(없으면 null).</summary>
	public static Java? FindBest(int minimumMajor = RequiredMajor) =>
			Candidates().Select(Inspect).OfType<Java>().Where(j => j.Major >= minimumMajor)
					.OrderByDescending(j => j.Major).FirstOrDefault();

	public static IEnumerable<string> Candidates()
	{
		var homes = new List<string>();
		if (Environment.GetEnvironmentVariable("JAVA_HOME") is { Length: > 0 } javaHome)
		{
			homes.Add(javaHome);
		}
		foreach (string root in new[]
		{
			Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Java"),
			Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Eclipse Adoptium"),
			Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Microsoft"),
			Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Zulu"),
			Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), ".jdks"),
		})
		{
			if (Directory.Exists(root))
			{
				homes.AddRange(Directory.GetDirectories(root));
			}
		}
		var seen = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
		foreach (string home in homes)
		{
			string exe = Path.Combine(home, "bin", "java.exe");
			if (File.Exists(exe) && seen.Add(Path.GetFullPath(exe)))
			{
				yield return exe;
			}
		}
		foreach (string dir in (Environment.GetEnvironmentVariable("PATH") ?? "").Split(Path.PathSeparator))
		{
			string exe = Path.Combine(dir.Trim(), "java.exe");
			if (dir.Length > 0 && File.Exists(exe) && seen.Add(Path.GetFullPath(exe)))
			{
				yield return exe;
			}
		}
	}

	/// <summary>JDK의 release 파일, 없으면 java -version 출력으로 버전을 읽는다.</summary>
	public static Java? Inspect(string executable)
	{
		string? home = Path.GetDirectoryName(Path.GetDirectoryName(executable));
		string release = home is null ? "" : Path.Combine(home, "release");
		if (File.Exists(release) && ReleaseRe().Match(File.ReadAllText(release)) is { Success: true } m)
		{
			return new Java(executable, int.Parse(m.Groups[1].Value), m.Value);
		}
		try
		{
			using var process = Process.Start(new ProcessStartInfo(executable, "-version")
			{
				RedirectStandardError = true, RedirectStandardOutput = true, UseShellExecute = false, CreateNoWindow = true,
			});
			if (process is null)
			{
				return null;
			}
			string output = process.StandardError.ReadToEnd() + process.StandardOutput.ReadToEnd();
			if (!process.WaitForExit(10_000))
			{
				process.Kill();
				return null;
			}
			return VersionOutputRe().Match(output) is { Success: true } v
					? new Java(executable, int.Parse(v.Groups[1].Value), v.Value) : null;
		}
		catch (System.ComponentModel.Win32Exception)
		{
			return null;
		}
	}
}
