using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Windows;
using System.Windows.Media;
using Mayhem.Launcher.Core;
using Mayhem.Launcher.Ui;
using Microsoft.Win32;

namespace Mayhem.Launcher.Client;

public sealed class ClientSettings
{
	public const string DefaultManifest = "https://github.com/LuMero-0003/augmented-minecraft-mayhem/releases/latest/download/manifest.json";

	public string Manifest { get; set; } = DefaultManifest;
	public string GameDir { get; set; } = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".mayhem");
	public int MemoryMb { get; set; } = 4096;
	public string? InstalledVersion { get; set; }
}

public partial class MainWindow : LauncherWindow
{
	const string SettingsName = "client";
	static readonly HttpClient Http = CreateHttp();
	bool historyLoading;
	readonly ClientSettings settings = LauncherSettings.Load<ClientSettings>(SettingsName);

	public MainWindow()
	{
		InitializeComponent();
		ManifestBox.Text = settings.Manifest;
		GameDirBox.Text = settings.GameDir;
		MemoryBox.Text = settings.MemoryMb.ToString();
		NewsList.ItemsSource = new[] { new NoteLine("불러오는 중...", false) };
		Loaded += async (_, _) =>
		{
			await RefreshVersionAsync();
			await CheckLauncherUpdateAsync();
		};
	}

	/// <summary>최신 버전과 업데이트 소식을 읽어 홈에 보인다. 실패해도 플레이 때 다시 읽는다.</summary>
	async Task RefreshVersionAsync()
	{
		string location = settings.Manifest;
		try
		{
			var manifest = await ManifestSource.LoadAsync(Http, location);
			if (location == settings.Manifest)
			{
				ShowVersion(manifest);
			}
		}
		catch (Exception e) when (IsExpected(e))
		{
			Log("최신 버전 확인 실패: " + e.Message);
			VersionText.Text = "설치된 버전: " + (settings.InstalledVersion ?? "없음");
			NewsTitle.Text = "업데이트 소식";
			NewsDate.Text = "";
			NewsList.ItemsSource = new[] { new NoteLine("최신 소식을 불러오지 못했습니다. 인터넷 연결을 확인하세요.", false) };
		}
	}

	void ShowVersion(Manifest manifest)
	{
		string latest = manifest.Version;
		VersionText.Text = settings.InstalledVersion is not string installed ? $"v{latest} 설치 필요"
				: installed == latest ? $"v{latest} 최신 버전" : $"v{installed} → v{latest} 업데이트";
		if (PlayButton.IsEnabled)
		{
			Progress.Value = settings.InstalledVersion == latest ? 1 : 0;
		}
		NewsTitle.Text = $"업데이트 소식 v{latest}";
		NewsDate.Text = ReleaseHistory.LocalDate(manifest.ReleasedAt);
		NewsList.ItemsSource = ReleaseHistory.Lines(manifest.Changelog, latest);
	}

	void SetStatus(string text, bool failed = false)
	{
		StatusText.Text = text;
		StatusText.Foreground = (Brush)FindResource(failed ? "Bad" : "Dim");
	}

	static bool IsExpected(Exception e) => e is InvalidOperationException or HttpRequestException or IOException
			or TaskCanceledException or UnauthorizedAccessException or System.Text.Json.JsonException;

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
		await LauncherUpdate.CleanupAsync(exe, Log);
		try
		{
			var found = await LauncherUpdate.CheckAsync(Http, LauncherUpdate.DefaultUrl, "client", current);
			if (found is null)
			{
				Log($"런처 {current}: 최신 버전입니다.");
				return;
			}
			var (file, version) = found.Value;
			if (MessageBox.Show(this, $"새 런처 {version}이(가) 있습니다(지금 {current}).\n지금 업데이트하고 다시 시작할까요?",
					"Mayhem 런처 업데이트", MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes)
			{
				Log($"런처 {version} 업데이트를 건너뛰었습니다.");
				return;
			}
			IsEnabled = false;
			Log($"런처 {version} 내려받는 중...");
			await LauncherUpdate.ApplyAsync(Http, file, exe);
			Process.Start(new ProcessStartInfo(exe) { UseShellExecute = true });
			Application.Current.Shutdown();
		}
		catch (Exception e) when (e is HttpRequestException or IOException or UnauthorizedAccessException
				or InvalidOperationException or TaskCanceledException or System.ComponentModel.Win32Exception)
		{
			IsEnabled = true;
			Log($"런처 업데이트 실패: {e.Message} (직접 받기: {LauncherUpdate.ReleasesPage})");
		}
	}

	static HttpClient CreateHttp()
	{
		var http = new HttpClient { Timeout = TimeSpan.FromMinutes(10) };
		http.DefaultRequestHeaders.UserAgent.ParseAdd("MayhemLauncher/0.1");
		return http;
	}

	void Log(string line) => Dispatcher.Invoke(() =>
	{
		LogBox.AppendText($"[{DateTime.Now:HH:mm:ss}] {line}\n");
		LogBox.ScrollToEnd();
	});

	void BrowseGameDir(object sender, RoutedEventArgs e)
	{
		var dialog = new OpenFolderDialog { Title = "Mayhem 게임 폴더", InitialDirectory = GameDirBox.Text };
		if (dialog.ShowDialog(this) == true)
		{
			GameDirBox.Text = dialog.FolderName;
		}
	}

	/// <summary>설정 화면 값을 검사해 저장한다. 잘못된 값이면 저장하지 않고 이유를 돌려준다.</summary>
	string? ApplySettings()
	{
		if (!int.TryParse(MemoryBox.Text, out int memory) || memory is < 1024 or > 65536)
		{
			return "메모리는 1024~65536 MB 사이로 입력하세요.";
		}
		string gameDir;
		try
		{
			gameDir = Path.GetFullPath(GameDirBox.Text.Trim());
		}
		catch (Exception ex) when (ex is ArgumentException or NotSupportedException or PathTooLongException)
		{
			return "게임 폴더 경로가 올바르지 않습니다.";
		}
		settings.Manifest = ManifestBox.Text.Trim();
		settings.GameDir = gameDir;
		settings.MemoryMb = memory;
		try
		{
			LauncherSettings.Save(SettingsName, settings);
		}
		catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
		{
			return "설정을 저장하지 못했습니다: " + ex.Message;
		}
		return null;
	}

	/// <summary>잘못된 값이 있으면 알리고 설정 화면에 머문다.</summary>
	bool TryApplySettings()
	{
		if (ApplySettings() is not string error)
		{
			return true;
		}
		ShowPage(SettingsPage);
		MessageBox.Show(this, error, "Mayhem", MessageBoxButton.OK, MessageBoxImage.Warning);
		return false;
	}

	/// <summary>화면 하나만 보인다. 업데이트 기록은 홈에서 여는 화면이라 홈 탭에 속한다.</summary>
	void ShowPage(UIElement page)
	{
		HomeTab.IsChecked = page != SettingsPage;
		SettingsTab.IsChecked = page == SettingsPage;
		foreach (UIElement each in new UIElement[] { HomePage, HistoryPage, SettingsPage })
		{
			each.Visibility = each == page ? Visibility.Visible : Visibility.Collapsed;
		}
	}

	void ShowSettings(object sender, RoutedEventArgs e) => ShowPage(SettingsPage);

	/// <summary>업데이트 기록을 연다. 한 번 읽으면 런처를 끌 때까지 다시 받지 않는다(실패하면 다시 시도 가능).</summary>
	async void ShowHistory(object sender, RoutedEventArgs e)
	{
		ShowPage(HistoryPage);
		HistoryBack.Focus();
		if (historyLoading || HistoryList.ItemsSource is not null)
		{
			return;
		}
		historyLoading = true;
		HistoryRetry.Visibility = Visibility.Collapsed;
		HistoryStatus.Text = "불러오는 중...";
		HistoryStatusBox.Visibility = Visibility.Visible;
		try
		{
			using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(20));
			HistoryList.ItemsSource = await ReleaseHistory.LoadAsync(Http, ct: timeout.Token);
			HistoryStatusBox.Visibility = Visibility.Collapsed;
		}
		catch (Exception ex) when (IsExpected(ex))
		{
			Log("업데이트 기록 읽기 실패: " + ex.Message);
			HistoryStatus.Text = "업데이트 기록을 불러오지 못했습니다. 인터넷 연결을 확인하고 다시 시도하세요.";
			HistoryRetry.Visibility = Visibility.Visible;
		}
		finally
		{
			historyLoading = false;
		}
	}

	async void ShowHome(object sender, RoutedEventArgs e)
	{
		string before = settings.Manifest;
		if (!TryApplySettings())
		{
			return;
		}
		ShowPage(HomePage);
		if (settings.Manifest != before)
		{
			await RefreshVersionAsync();
		}
	}

	void OnClosing(object? sender, System.ComponentModel.CancelEventArgs e)
	{
		// 창을 닫는 중이라 잘못된 값은 저장하지 않고 넘어간다
		ApplySettings();
	}

	async void Play(object sender, RoutedEventArgs e)
	{
		if (!TryApplySettings())
		{
			return;
		}
		if (OfficialLauncher.IsRunning())
		{
			MessageBox.Show(this, "공식 마인크래프트 런처를 닫은 뒤 다시 눌러 주세요.\n(켜져 있으면 프로필 설정이 덮어써질 수 있습니다)",
					"Mayhem", MessageBoxButton.OK, MessageBoxImage.Information);
			return;
		}
		string gameDir = settings.GameDir;
		int memory = settings.MemoryMb;

		PlayButton.IsEnabled = false;
		Progress.Value = 0;
		SetStatus("최신 버전을 확인하는 중...");
		try
		{
			Log("매니페스트 확인 중: " + settings.Manifest);
			var manifest = await ManifestSource.LoadAsync(Http, settings.Manifest);
			Log($"최신 버전 {manifest.Version} (Minecraft {manifest.Minecraft}, Fabric Loader {manifest.FabricLoader})");

			SetStatus("모드를 맞추는 중...");
			var result = await new ModSync(Http, Log, new Progress<double>(v => Progress.Value = v)).SyncAsync(manifest, Path.Combine(gameDir, "mods"));
			Log($"모드: 새로 받음 {result.Downloaded.Count}, 최신 {result.UpToDate.Count}, 정리 {result.Removed.Count}");

			string minecraftDir = OfficialLauncher.DefaultMinecraftDir;
			SetStatus("게임을 준비하는 중...");
			string versionId = await FabricMeta.InstallClientVersionAsync(Http, minecraftDir, manifest.Minecraft, manifest.FabricLoader);
			Log("Fabric 버전 설치: " + versionId);

			OfficialLauncher.UpsertProfile(OfficialLauncher.ProfilesPath(minecraftDir), "Mayhem", versionId, gameDir,
					$"-Xmx{memory}M -XX:+UseG1GC", DateTime.Now);
			Log("공식 런처에 'Mayhem' 프로필을 넣었습니다.");
			if (OfficialLauncher.EnsureDefaultLanguage(gameDir, "ko_kr"))
			{
				Log("게임 언어 기본값을 한국어로 정했습니다(게임 설정에서 바꿀 수 있습니다).");
			}

			settings.InstalledVersion = manifest.Version;
			LauncherSettings.Save(SettingsName, settings);
			ShowVersion(manifest);
			Progress.Value = 1;

			if (OfficialLauncher.Open())
			{
				Log("공식 런처를 열었습니다. 'Mayhem' 프로필을 고르고 플레이를 누르세요.");
				SetStatus("공식 런처를 열었습니다. 'Mayhem' 프로필을 고르고 플레이를 누르세요.");
			}
			else
			{
				Log("공식 마인크래프트 런처를 찾지 못했습니다. 설치한 뒤 'Mayhem' 프로필로 실행하세요.");
				SetStatus("공식 마인크래프트 런처를 찾지 못했습니다. 설치한 뒤 'Mayhem' 프로필로 실행하세요.", failed: true);
			}
		}
		catch (Exception ex) when (IsExpected(ex))
		{
			Log("실패: " + ex.Message);
			SetStatus("실패: " + ex.Message, failed: true);
			Progress.Value = 0;
			Log("받다가 실패한 파일은 바꾸지 않았습니다. 문제를 해결한 뒤 다시 누르면 남은 단계부터 이어집니다.");
		}
		finally
		{
			PlayButton.IsEnabled = true;
		}
	}
}
