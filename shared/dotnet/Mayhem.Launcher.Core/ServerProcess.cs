using System.Diagnostics;

namespace Mayhem.Launcher.Core;

/// <summary>Fabric 서버 프로세스: 시작·콘솔 입출력·정상 종료(stop 명령, 시간 초과 시 강제 종료).</summary>
public sealed class ServerProcess(string java, string serverDir, int memoryMb) : IDisposable
{
	Process? process;

	public event Action<string>? Output;
	public event Action<int>? Exited;

	public bool Running => process is { HasExited: false };

	public void Start()
	{
		if (Running)
		{
			throw new InvalidOperationException("server is already running");
		}
		var info = new ProcessStartInfo(java)
		{
			WorkingDirectory = serverDir,
			RedirectStandardInput = true,
			RedirectStandardOutput = true,
			RedirectStandardError = true,
			UseShellExecute = false,
			CreateNoWindow = true,
			StandardOutputEncoding = System.Text.Encoding.UTF8,
			StandardErrorEncoding = System.Text.Encoding.UTF8,
		};
		info.ArgumentList.Add($"-Xmx{memoryMb}M");
		info.ArgumentList.Add("-Dfile.encoding=UTF-8");
		info.ArgumentList.Add("-jar");
		info.ArgumentList.Add(ServerInstall.LaunchJar);
		info.ArgumentList.Add("nogui");
		var started = new Process { StartInfo = info, EnableRaisingEvents = true };
		started.OutputDataReceived += (_, e) => { if (e.Data is not null) Output?.Invoke(e.Data); };
		started.ErrorDataReceived += (_, e) => { if (e.Data is not null) Output?.Invoke(e.Data); };
		started.Exited += (_, _) => Exited?.Invoke(started.ExitCode);
		started.Start();
		started.BeginOutputReadLine();
		started.BeginErrorReadLine();
		process = started;
	}

	public void Send(string command)
	{
		if (Running && command.Length > 0 && !command.Contains('\n'))
		{
			process!.StandardInput.WriteLine(command);
		}
	}

	/// <summary>stop 명령을 보내고 기다린다. 시간 안에 안 끝나면 강제 종료(월드 저장이 안 될 수 있음).</summary>
	public async Task StopAsync(TimeSpan timeout)
	{
		if (!Running)
		{
			return;
		}
		Send("stop");
		using var cts = new CancellationTokenSource(timeout);
		try
		{
			await process!.WaitForExitAsync(cts.Token);
		}
		catch (OperationCanceledException)
		{
			Output?.Invoke("[런처] 시간 안에 종료되지 않아 강제 종료합니다.");
			process!.Kill(entireProcessTree: true);
		}
	}

	public void Dispose() => process?.Dispose();
}
