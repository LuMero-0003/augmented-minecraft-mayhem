using System.Globalization;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;

namespace Mayhem.Launcher.Core;

/// <summary>서버 접속 포트(server.properties의 server-port). 값은 그 파일에만 두고 런처 설정에는 저장하지 않는다.</summary>
public static class ServerPort
{
	public const int Default = 25565;
	const string Key = "server-port";

	public static bool TryParse(string? text, out int port) =>
			int.TryParse(text, NumberStyles.None, CultureInfo.InvariantCulture, out port) && port is >= 1 and <= 65535;

	/// <summary>파일이나 값이 없거나 잘못된 값이면 기본 포트.</summary>
	public static int Read(string serverDir) =>
			TryParse(ServerWorld.ReadProperty(serverDir, Key), out int port) ? port : Default;

	/// <summary>지금 값과 다를 때만 그 줄을 바꾼다. 서버가 멈춰 있을 때만 호출한다.</summary>
	public static void Write(string serverDir, int port)
	{
		if (port is < 1 or > 65535)
		{
			throw new ArgumentOutOfRangeException(nameof(port));
		}
		if (Read(serverDir) != port)
		{
			ServerWorld.WriteProperty(serverDir, Key, port.ToString(CultureInfo.InvariantCulture));
		}
	}

	/// <summary>쓰고 있지 않은 무작위 포트. 바닐라 LAN 서버 열기처럼 포트 0으로 열어 운영체제가 고른 번호를 쓴다.</summary>
	public static int Random()
	{
		var listener = new TcpListener(IPAddress.Any, 0);
		listener.Start();
		try
		{
			return ((IPEndPoint)listener.LocalEndpoint).Port;
		}
		finally
		{
			listener.Stop();
		}
	}

	/// <summary>이 PC의 다른 프로그램이 이미 그 TCP 포트를 쓰고 있는가</summary>
	public static bool InUse(int port) =>
			IPGlobalProperties.GetIPGlobalProperties().GetActiveTcpListeners().Any(e => e.Port == port);
}
