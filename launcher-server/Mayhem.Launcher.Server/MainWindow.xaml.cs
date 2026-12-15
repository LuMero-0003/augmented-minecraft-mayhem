using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
using Mayhem.Launcher.Core;
using Mayhem.Launcher.Ui;
using Microsoft.Win32;

namespace Mayhem.Launcher.Server;

public sealed class ServerSettings
{
	public string Manifest { get; set; } = "https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/latest/download/manifest.json";
	/// <summary>문서 폴더는 OneDrive로 동기화되는 경우가 많아(월드 파일 충돌·용량) 사용자 폴더 바로 아래를 기본으로 한다.</summary>
	public string ServerDir { get; set; } = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.UserProfile), "MayhemServer");
	public string Java { get; set; } = "";
	public int MemoryMb { get; set; } = 4096;
}

public partial class MainWindow : LauncherWindow
{
	const string SettingsName = "server";
	const int MaxConsoleChars = 400_000;
	static readonly HttpClient Http = CreateHttp();
	readonly ServerSettings settings = LauncherSettings.Load<ServerSettings>(SettingsName);
	ServerProcess? server;
	bool closingAfterStop;
	/// <summary>포트·EULA를 읽어 온 폴더(칸의 폴더가 바뀌었을 때만 다시 읽는다)</summary>
	string? loadedDir;
	/// <summary><see cref="SaveSettings"/>에서 검사를 통과한 포트</summary>
	int port = ServerPort.Default;

	public MainWindow()
	{
		InitializeComponent();
		ManifestBox.Text = settings.Manifest;
		ServerDirBox.Text = settings.ServerDir;
		MemoryBox.Text = settings.MemoryMb.ToString();
		JavaBox.Text = settings.Java.Length > 0 ? settings.Java : JavaFinder.FindBest()?.Executable ?? "";
		if (JavaBox.Text.Length == 0)
		{
			Print($"[런처] Java {JavaFinder.RequiredMajor} 이상을 찾지 못했습니다. https://adoptium.net 에서 설치한 뒤 '자동 찾기'를 누르세요.");
		}
		LoadServerDir();
		UpdateButtons();
		Loaded += async (_, _) => await CheckLauncherUpdateAsync();
	}

	/// <summary>시작할 때 런처 자기 업데이트 확인(단일 EXE로 실행했을 때만). 실패해도 런처는 그대로 쓴다.</summary>
	async Task CheckLauncherUpdateAsync()
	{
		var assembly = typeof(MainWindow).Assembly;
		var current = LauncherUpdate.CurrentVersion(assembly);
		Title += $" {current}";
		string? exe = LauncherUpdate.UpdatableExePath(assembly);
		if (exe is null)
		{
			return;
		}
		await LauncherUpdate.CleanupAsync(exe, Print);
		try
		{
			var found = await LauncherUpdate.CheckAsync(Http, LauncherUpdate.DefaultUrl, "server", current);
			if (found is null)
			{
				Print($"런처 {current}: 최신 버전입니다.");
				return;
			}
			var (file, version) = found.Value;
			if (MessageBox.Show(this, $"새 런처 {version}이(가) 있습니다(지금 {current}).\n지금 업데이트하고 다시 시작할까요?",
					"Mayhem 런처 업데이트", MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes || server?.Running == true)
			{
				Print($"런처 {version} 업데이트를 건너뛰었습니다.");
				return;
			}
			IsEnabled = false;
			Print($"런처 {version} 내려받는 중...");
			await LauncherUpdate.ApplyAsync(Http, file, exe);
			Process.Start(new ProcessStartInfo(exe) { UseShellExecute = true });
			Application.Current.Shutdown();
		}
		catch (Exception e) when (e is HttpRequestException or IOException or UnauthorizedAccessException
				or InvalidOperationException or TaskCanceledException or System.ComponentModel.Win32Exception)
		{
			IsEnabled = true;
			Print($"런처 업데이트 실패: {e.Message} (직접 받기: {LauncherUpdate.ReleasesPage})");
		}
	}

	static HttpClient CreateHttp()
	{
		var http = new HttpClient { Timeout = TimeSpan.FromMinutes(10) };
		http.DefaultRequestHeaders.UserAgent.ParseAdd("MayhemServerLauncher/0.1");
		return http;
	}

	void Print(string line) => Dispatcher.BeginInvoke(() =>
	{
		ConsoleBox.AppendText(line + "\n");
		if (ConsoleBox.Text.Length > MaxConsoleChars)
		{
			ConsoleBox.Text = ConsoleBox.Text[^(MaxConsoleChars / 2)..];
		}
		ConsoleBox.ScrollToEnd();
	});

	/// <summary>서버 폴더의 포트(server.properties)와 EULA 동의를 화면에 읽어 온다.</summary>
	void LoadServerDir()
	{
		string dir = ServerDirBox.Text.Trim();
		if (dir == loadedDir)
		{
			return;
		}
		loadedDir = dir;
		try
		{
			PortBox.Text = ServerPort.Read(dir).ToString();
			EulaBox.IsChecked = ServerInstall.EulaAccepted(dir);
		}
		catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
		{
			PortBox.Text = ServerPort.Default.ToString();
			EulaBox.IsChecked = false;
			Print("[런처] 서버 폴더의 설정을 읽지 못했습니다: " + ex.Message);
		}
	}

	void ServerDirChanged(object sender, RoutedEventArgs e) => LoadServerDir();

	/// <summary>포트 칸 값을 server.properties에 쓴다. 폴더가 있고 서버가 멈춰 있을 때만 호출한다.</summary>
	bool SavePort()
	{
		try
		{
			ServerPort.Write(settings.ServerDir, port);
			return true;
		}
		catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
		{
			Print("[런처] 포트를 저장하지 못했습니다: " + ex.Message);
			return false;
		}
	}

	void RandomPort(object sender, RoutedEventArgs e)
	{
		try
		{
			PortBox.Text = ServerPort.Random().ToString();
		}
		catch (System.Net.Sockets.SocketException ex)
		{
			Print("[런처] 빈 포트를 찾지 못했습니다: " + ex.Message);
		}
	}

	void ShowPage(bool console)
	{
		ConsoleTab.IsChecked = console;
		SettingsTab.IsChecked = !console;
		ConsolePage.Visibility = console ? Visibility.Visible : Visibility.Collapsed;
		SettingsPage.Visibility = console ? Visibility.Collapsed : Visibility.Visible;
	}

	void ShowConsole(object sender, RoutedEventArgs e) => ShowPage(console: true);

	void ShowSettings(object sender, RoutedEventArgs e) => ShowPage(console: false);

	bool SaveSettings()
	{
		LoadServerDir();
		if (!ServerPort.TryParse(PortBox.Text.Trim(), out port))
		{
			MessageBox.Show(this, "포트는 1~65535 사이의 숫자로 입력하세요. (기본 25565)", "Mayhem", MessageBoxButton.OK, MessageBoxImage.Warning);
			return false;
		}
		if (!int.TryParse(MemoryBox.Text, out int memory) || memory is < 1024 or > 262144)
		{
			MessageBox.Show(this, "메모리는 1024~262144 MB 사이로 입력하세요.", "Mayhem", MessageBoxButton.OK, MessageBoxImage.Warning);
			return false;
		}
		try
		{
			settings.ServerDir = Path.GetFullPath(ServerDirBox.Text.Trim());
		}
		catch (Exception ex) when (ex is ArgumentException or NotSupportedException or PathTooLongException)
		{
			MessageBox.Show(this, "서버 폴더 경로가 올바르지 않습니다.", "Mayhem", MessageBoxButton.OK, MessageBoxImage.Warning);
			return false;
		}
		settings.Manifest = ManifestBox.Text.Trim();
		settings.Java = JavaBox.Text.Trim();
		settings.MemoryMb = memory;
		LauncherSettings.Save(SettingsName, settings);
		return true;
	}

	void UpdateButtons()
	{
		bool running = server?.Running == true;
		StartButton.IsEnabled = !running && EulaBox.IsChecked == true;
		StopButton.IsEnabled = running;
		InstallButton.IsEnabled = !running;
		ResetWorldButton.IsEnabled = !running;
		EulaBox.IsEnabled = !running;
		ServerDirBox.IsEnabled = !running;
		BrowseButton.IsEnabled = !running;
		PortBox.IsEnabled = !running;
		RandomPortButton.IsEnabled = !running;
		MemoryBox.IsEnabled = !running;
		SeedBox.IsEnabled = !running;
		StatusText.Text = running ? "실행 중" : "정지됨";
		StatusText.Foreground = (Brush)FindResource(running ? "Good" : "Dim");
	}

	void BrowseServerDir(object sender, RoutedEventArgs e)
	{
		var dialog = new OpenFolderDialog { Title = "서버 폴더", InitialDirectory = ServerDirBox.Text };
		if (dialog.ShowDialog(this) == true)
		{
			ServerDirBox.Text = dialog.FolderName;
			LoadServerDir();
		}
	}

	void DetectJava(object sender, RoutedEventArgs e)
	{
		var java = JavaFinder.FindBest();
		JavaBox.Text = java?.Executable ?? "";
		Print(java is null ? $"[런처] Java {JavaFinder.RequiredMajor} 이상을 찾지 못했습니다." : $"[런처] Java {java.Major}: {java.Executable}");
	}

	void OpenLink(object sender, System.Windows.Navigation.RequestNavigateEventArgs e)
	{
		Process.Start(new ProcessStartInfo(e.Uri.AbsoluteUri) { UseShellExecute = true });
		e.Handled = true;
	}

	void EulaChanged(object sender, RoutedEventArgs e) => UpdateButtons();

	void ResetWorld(object sender, RoutedEventArgs e)
	{
		if (server?.Running == true || !SaveSettings())
		{
			return;
		}
		string dir = settings.ServerDir;
		string seed = SeedBox.Text.Trim();
		if (seed.Length > 0 && !ServerWorld.IsValidSeed(seed))
		{
			Print("시드는 영문·숫자·_ . - 만 쓸 수 있습니다(최대 64자).");
			return;
		}
		try
		{
			string level = ServerWorld.LevelName(dir);
			if (MessageBox.Show(this,
					$"월드 '{level}'을(를) 초기화할까요?\n\n지금 월드는 지우지 않고 '{level}-backup-날짜' 폴더로 옮깁니다.\n"
					+ $"다음 시작 때 {(seed.Length > 0 ? $"시드 {seed}" : "무작위 시드")}로 새 월드를 만듭니다.",
					"월드 초기화", MessageBoxButton.YesNo, MessageBoxImage.Warning) != MessageBoxResult.Yes)
			{
				return;
			}
			var result = ServerWorld.Reset(dir, seed, DateTime.Now);
			Print(result.BackupPath is null
					? $"월드 '{result.LevelName}'이(가) 아직 없습니다. 다음 시작 때 시드 {result.Seed}로 만듭니다."
					: $"월드를 {result.BackupPath}로 옮겼습니다. 다음 시작 때 시드 {result.Seed}로 새 월드를 만듭니다.");
		}
		catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or InvalidOperationException)
		{
			Print($"월드 초기화 실패: {ex.Message}");
		}
	}

	async void Install(object sender, RoutedEventArgs e)
	{
		if (!SaveSettings())
		{
			return;
		}
		InstallButton.IsEnabled = false;
		try
		{
			Print("[런처] 매니페스트 확인 중: " + settings.Manifest);
			var manifest = await ManifestSource.LoadAsync(Http, settings.Manifest);
			Print($"[런처] Mayhem {manifest.Version} 설치 중 → {settings.ServerDir}");
			await ServerInstall.InstallAsync(Http, manifest, settings.ServerDir, line => Print("[런처] " + line));
			SavePort();
			Print("[런처] 설치 완료.");
		}
		catch (Exception ex) when (ex is InvalidOperationException or HttpRequestException or IOException
				or TaskCanceledException or UnauthorizedAccessException or System.Text.Json.JsonException or ArgumentException)
		{
			Print("[런처] 설치 실패: " + ex.Message);
		}
		finally
		{
			UpdateButtons();
		}
	}

	void StartServer(object sender, RoutedEventArgs e)
	{
		if (!SaveSettings())
		{
			return;
		}
		if (!File.Exists(Path.Combine(settings.ServerDir, ServerInstall.LaunchJar)))
		{
			Print("[런처] 먼저 '설치·업데이트'를 누르세요.");
			return;
		}
		var java = File.Exists(settings.Java) ? JavaFinder.Inspect(settings.Java) : null;
		if (java is null || java.Major < JavaFinder.RequiredMajor)
		{
			Print($"[런처] Java {JavaFinder.RequiredMajor} 이상의 java.exe를 지정하세요. 현재: {(java is null ? "없음" : java.Major)}");
			return;
		}
		if (EulaBox.IsChecked == true && !ServerInstall.EulaAccepted(settings.ServerDir))
		{
			ServerInstall.AcceptEula(settings.ServerDir, DateTime.Now);
			Print("[런처] EULA 동의를 eula.txt에 기록했습니다.");
		}
		if (ServerPort.InUse(port))
		{
			Print($"[런처] 포트 {port}: 이 PC의 다른 프로그램이 이미 쓰고 있습니다.\n[런처] 다른 포트를 입력하거나 그 프로그램을 종료하세요.");
			return;
		}
		if (!SavePort())
		{
			return;
		}
		server = new ServerProcess(java.Executable, settings.ServerDir, settings.MemoryMb);
		server.Output += Print;
		server.Exited += code => Dispatcher.BeginInvoke(() =>
		{
			Print($"[런처] 서버가 종료되었습니다 (코드 {code}).");
			UpdateButtons();
			if (closingAfterStop)
			{
				Close();
			}
		});
		server.Start();
		Print($"[런처] 서버 시작 (Java {java.Major}, 메모리 {settings.MemoryMb} MB, 포트 {port})");
		if (port != ServerPort.Default)
		{
			Print($"[런처] 접속 주소: <서버 주소>:{port}");
		}
		UpdateButtons();
	}

	async void StopServer(object sender, RoutedEventArgs e)
	{
		if (server is null)
		{
			return;
		}
		StopButton.IsEnabled = false;
		await server.StopAsync(TimeSpan.FromSeconds(60));
	}

	void SendCommand(object sender, RoutedEventArgs e)
	{
		string command = CommandBox.Text.Trim();
		if (command.Length == 0 || server?.Running != true)
		{
			return;
		}
		Print("> " + command);
		server.Send(command);
		CommandBox.Clear();
	}

	void CommandKeyDown(object sender, KeyEventArgs e)
	{
		if (e.Key == Key.Enter)
		{
			SendCommand(sender, e);
		}
	}

	async void OnClosing(object? sender, System.ComponentModel.CancelEventArgs e)
	{
		if (server?.Running != true)
		{
			return;
		}
		e.Cancel = true;
		if (closingAfterStop)
		{
			return;
		}
		if (MessageBox.Show(this, "서버가 실행 중입니다. 저장하고 종료한 뒤 창을 닫을까요?", "Mayhem",
				MessageBoxButton.OKCancel, MessageBoxImage.Question) == MessageBoxResult.OK)
		{
			closingAfterStop = true;
			await server.StopAsync(TimeSpan.FromSeconds(60));
		}
	}
}
