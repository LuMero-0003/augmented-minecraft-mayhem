using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Windows;
using Mayhem.Launcher.Core;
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

public partial class MainWindow : Window
{
	const string SettingsName = "client";
	static readonly HttpClient Http = CreateHttp();
	readonly ClientSettings settings = LauncherSettings.Load<ClientSettings>(SettingsName);

	public MainWindow()
	{
		InitializeComponent();
		ManifestBox.Text = settings.Manifest;
		GameDirBox.Text = settings.GameDir;
		MemoryBox.Text = settings.MemoryMb.ToString();
		VersionText.Text = "설치된 버전: " + (settings.InstalledVersion ?? "없음");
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

	async void Play(object sender, RoutedEventArgs e)
	{
		if (!int.TryParse(MemoryBox.Text, out int memory) || memory is < 1024 or > 65536)
		{
			MessageBox.Show(this, "메모리는 1024~65536 MB 사이로 입력하세요.", "Mayhem", MessageBoxButton.OK, MessageBoxImage.Warning);
			return;
		}
		string gameDir;
		try
		{
			gameDir = Path.GetFullPath(GameDirBox.Text.Trim());
		}
		catch (Exception ex) when (ex is ArgumentException or NotSupportedException or PathTooLongException)
		{
			MessageBox.Show(this, "게임 폴더 경로가 올바르지 않습니다.", "Mayhem", MessageBoxButton.OK, MessageBoxImage.Warning);
			return;
		}
		if (OfficialLauncher.IsRunning())
		{
			MessageBox.Show(this, "공식 마인크래프트 런처를 닫은 뒤 다시 눌러 주세요.\n(켜져 있으면 프로필 설정이 덮어써질 수 있습니다)",
					"Mayhem", MessageBoxButton.OK, MessageBoxImage.Information);
			return;
		}
		settings.Manifest = ManifestBox.Text.Trim();
		settings.GameDir = gameDir;
		settings.MemoryMb = memory;
		LauncherSettings.Save(SettingsName, settings);

		PlayButton.IsEnabled = false;
		try
		{
			Log("매니페스트 확인 중: " + settings.Manifest);
			var manifest = await ManifestSource.LoadAsync(Http, settings.Manifest);
			Log($"최신 버전 {manifest.Version} (Minecraft {manifest.Minecraft}, Fabric Loader {manifest.FabricLoader})");

			var result = await new ModSync(Http, Log).SyncAsync(manifest, Path.Combine(gameDir, "mods"));
			Log($"모드: 새로 받음 {result.Downloaded.Count}, 최신 {result.UpToDate.Count}, 정리 {result.Removed.Count}");

			string minecraftDir = OfficialLauncher.DefaultMinecraftDir;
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
			VersionText.Text = "설치된 버전: " + manifest.Version;

			if (OfficialLauncher.Open())
			{
				Log("공식 런처를 열었습니다. 'Mayhem' 프로필을 고르고 플레이를 누르세요.");
			}
			else
			{
				Log("공식 마인크래프트 런처를 찾지 못했습니다. 설치한 뒤 'Mayhem' 프로필로 실행하세요.");
			}
		}
		catch (Exception ex) when (ex is InvalidOperationException or HttpRequestException or IOException
				or TaskCanceledException or UnauthorizedAccessException or System.Text.Json.JsonException)
		{
			Log("실패: " + ex.Message);
			Log("받다가 실패한 파일은 바꾸지 않았습니다. 문제를 해결한 뒤 다시 누르면 남은 단계부터 이어집니다.");
		}
		finally
		{
			PlayButton.IsEnabled = true;
		}
	}
}
