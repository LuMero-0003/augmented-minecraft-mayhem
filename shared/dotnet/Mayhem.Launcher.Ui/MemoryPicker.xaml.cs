using System.Globalization;
using System.Windows;
using System.Windows.Controls;

namespace Mayhem.Launcher.Ui;

/// <summary>메모리 선택: 막대(이 PC 메모리까지, 512 MB 단위) + 직접 입력 칸. 실제 값은 입력 칸이 기준이다.</summary>
public partial class MemoryPicker : UserControl
{
	bool syncing;

	public MemoryPicker()
	{
		InitializeComponent();
		long totalMb = GC.GetGCMemoryInfo().TotalAvailableMemoryBytes / (1024 * 1024);
		Bar.Maximum = Math.Clamp(totalMb / 512 * 512, 4096, 65536);
	}

	public string Text
	{
		get => Box.Text;
		set => Box.Text = value;
	}

	void BoxChanged(object sender, TextChangedEventArgs e)
	{
		if (!syncing && int.TryParse(Box.Text, NumberStyles.None, CultureInfo.InvariantCulture, out int mb))
		{
			syncing = true;
			Bar.Value = Math.Clamp(mb, Bar.Minimum, Bar.Maximum);
			syncing = false;
		}
	}

	void BarChanged(object sender, RoutedPropertyChangedEventArgs<double> e)
	{
		if (!syncing && Box is not null)
		{
			syncing = true;
			Box.Text = ((int)Bar.Value).ToString(CultureInfo.InvariantCulture);
			syncing = false;
		}
	}
}
