using System.Diagnostics;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Navigation;

namespace Mayhem.Launcher.Ui;

/// <summary>비공식 안내와 제작자·문의 이메일(Minecraft 사용 지침). 두 런처의 모든 화면 아래에 보인다.</summary>
public partial class LegalNotice : UserControl
{
	public LegalNotice() => InitializeComponent();

	void OpenMail(object sender, RequestNavigateEventArgs e)
	{
		e.Handled = true;
		try
		{
			Process.Start(new ProcessStartInfo(e.Uri.AbsoluteUri) { UseShellExecute = true });
		}
		catch (System.ComponentModel.Win32Exception)
		{
			// 메일 앱이 없는 PC: 주소를 복사해 준다
			Clipboard.SetText("lumero00003@gmail.com");
			MessageBox.Show("메일 앱을 열 수 없어 주소를 복사했습니다.\nlumero00003@gmail.com", "문의");
		}
	}
}
