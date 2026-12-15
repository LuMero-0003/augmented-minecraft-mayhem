using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;

namespace Mayhem.Launcher.Ui;

/// <summary>모서리를 비스듬히 깎은 테두리(증강 카드·금색 버튼 모양). 안쪽 여백은 Padding.</summary>
public sealed class ChamferBorder : Decorator
{
	static DependencyProperty Register<T>(string name, T value, bool measure = false) => DependencyProperty.Register(name, typeof(T), typeof(ChamferBorder),
			new FrameworkPropertyMetadata(value, measure ? FrameworkPropertyMetadataOptions.AffectsMeasure | FrameworkPropertyMetadataOptions.AffectsRender
					: FrameworkPropertyMetadataOptions.AffectsRender));

	public static readonly DependencyProperty BackgroundProperty = Register<Brush?>(nameof(Background), null);
	public static readonly DependencyProperty BorderBrushProperty = Register<Brush?>(nameof(BorderBrush), null);
	public static readonly DependencyProperty StrokeProperty = Register(nameof(Stroke), 1.0);
	public static readonly DependencyProperty CutProperty = Register(nameof(Cut), 8.0);
	public static readonly DependencyProperty PaddingProperty = Register(nameof(Padding), new Thickness(), measure: true);

	public Brush? Background { get => (Brush?)GetValue(BackgroundProperty); set => SetValue(BackgroundProperty, value); }
	public Brush? BorderBrush { get => (Brush?)GetValue(BorderBrushProperty); set => SetValue(BorderBrushProperty, value); }
	public double Stroke { get => (double)GetValue(StrokeProperty); set => SetValue(StrokeProperty, value); }
	public double Cut { get => (double)GetValue(CutProperty); set => SetValue(CutProperty, value); }
	public Thickness Padding { get => (Thickness)GetValue(PaddingProperty); set => SetValue(PaddingProperty, value); }

	protected override Size MeasureOverride(Size constraint)
	{
		double w = Padding.Left + Padding.Right, h = Padding.Top + Padding.Bottom;
		if (Child is null)
		{
			return new Size(w, h);
		}
		Child.Measure(new Size(Math.Max(0, constraint.Width - w), Math.Max(0, constraint.Height - h)));
		return new Size(Child.DesiredSize.Width + w, Child.DesiredSize.Height + h);
	}

	protected override Size ArrangeOverride(Size size)
	{
		Child?.Arrange(new Rect(Padding.Left, Padding.Top, Math.Max(0, size.Width - Padding.Left - Padding.Right),
				Math.Max(0, size.Height - Padding.Top - Padding.Bottom)));
		return size;
	}

	protected override void OnRender(DrawingContext dc)
	{
		double inset = Stroke / 2, l = inset, t = inset, r = RenderSize.Width - inset, b = RenderSize.Height - inset;
		if (r <= l || b <= t)
		{
			return;
		}
		double c = Math.Min(Cut, Math.Min(r - l, b - t) / 2);
		var shape = new StreamGeometry();
		using (var g = shape.Open())
		{
			g.BeginFigure(new Point(l + c, t), true, true);
			g.PolyLineTo([new(r - c, t), new(r, t + c), new(r, b - c), new(r - c, b), new(l + c, b), new(l, b - c), new(l, t + c)], true, false);
		}
		shape.Freeze();
		dc.DrawGeometry(Background, BorderBrush is null || Stroke <= 0 ? null : new Pen(BorderBrush, Stroke), shape);
	}
}
