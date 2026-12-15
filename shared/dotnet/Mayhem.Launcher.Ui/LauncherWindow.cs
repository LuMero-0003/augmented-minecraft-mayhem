using System.Windows;
using System.Windows.Input;

namespace Mayhem.Launcher.Ui;

/// <summary>두 런처의 창: 시스템 제목줄 대신 Theme.xaml의 창 틀(오른쪽 위 최소화·최대화·닫기)을 쓴다.</summary>
public class LauncherWindow : Window
{
	public LauncherWindow()
	{
		SetResourceReference(StyleProperty, typeof(LauncherWindow));
		CommandBindings.Add(new CommandBinding(SystemCommands.MinimizeWindowCommand, (_, _) => SystemCommands.MinimizeWindow(this)));
		CommandBindings.Add(new CommandBinding(SystemCommands.MaximizeWindowCommand, (_, _) =>
		{
			if (WindowState == WindowState.Maximized)
			{
				SystemCommands.RestoreWindow(this);
			}
			else
			{
				SystemCommands.MaximizeWindow(this);
			}
		}));
		CommandBindings.Add(new CommandBinding(SystemCommands.CloseWindowCommand, (_, _) => SystemCommands.CloseWindow(this)));
	}
}
