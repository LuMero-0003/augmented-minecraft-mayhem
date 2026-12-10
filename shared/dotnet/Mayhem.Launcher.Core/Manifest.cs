using System.Text.Json;
using System.Text.Json.Serialization;
using System.Text.RegularExpressions;

namespace Mayhem.Launcher.Core;

/// <summary>배포 매니페스트(shared/README.md, schemaVersion 1).</summary>
public sealed record Manifest(
	[property: JsonPropertyName("schemaVersion")] int SchemaVersion,
	[property: JsonPropertyName("modId")] string ModId,
	[property: JsonPropertyName("version")] string Version,
	[property: JsonPropertyName("minecraft")] string Minecraft,
	[property: JsonPropertyName("fabricLoader")] string FabricLoader,
	[property: JsonPropertyName("releasedAt")] string ReleasedAt,
	[property: JsonPropertyName("files")] IReadOnlyList<ManifestFile> Files,
	[property: JsonPropertyName("changelog")] string? Changelog = null)
{
	public ManifestFile ModFile => Files.Single(f => f.Type == "mod");
}

public sealed record ManifestFile(
	[property: JsonPropertyName("type")] string Type,
	[property: JsonPropertyName("name")] string Name,
	[property: JsonPropertyName("url")] string Url,
	[property: JsonPropertyName("sha256")] string Sha256,
	[property: JsonPropertyName("size")] long Size,
	[property: JsonPropertyName("required")] bool Required);

/// <summary>shared/tools/manifest.py와 같은 규칙. 하나라도 어기면 런처는 아무것도 바꾸지 않는다.</summary>
public static partial class ManifestValidator
{
	public const int SchemaVersion = 1;
	public const string ModId = "mayhem";
	public const long MaxSize = 512L * 1024 * 1024;

	static readonly HashSet<string> TopKeys = ["schemaVersion", "modId", "version", "minecraft", "fabricLoader", "releasedAt", "files", "changelog"];
	static readonly HashSet<string> FileKeys = ["type", "name", "url", "sha256", "size", "required"];

	[GeneratedRegex(@"^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)(-[0-9A-Za-z.-]+)?$")] private static partial Regex VersionRe();
	[GeneratedRegex(@"^[0-9]+\.[0-9]+\.[0-9]+$")] private static partial Regex LoaderRe();
	[GeneratedRegex(@"^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}Z$")] private static partial Regex TimeRe();
	[GeneratedRegex(@"^[A-Za-z0-9][A-Za-z0-9._+-]{0,127}\.jar$")] private static partial Regex NameRe();
	[GeneratedRegex(@"^[0-9a-f]{64}$")] private static partial Regex ShaRe();
	[GeneratedRegex(@"\s")] private static partial Regex SpaceRe();

	/// <summary>JSON 원문을 검사하고 통과하면 모델로 읽는다.</summary>
	public static (Manifest? Manifest, IReadOnlyList<string> Errors) Parse(string json)
	{
		JsonElement root;
		try
		{
			root = JsonDocument.Parse(json).RootElement;
		}
		catch (JsonException e)
		{
			return (null, [$"invalid JSON: {e.Message}"]);
		}
		var errors = Validate(root);
		return errors.Count > 0 ? (null, errors) : (root.Deserialize<Manifest>(), errors);
	}

	public static List<string> Validate(JsonElement root)
	{
		var errors = new List<string>();
		if (root.ValueKind != JsonValueKind.Object)
		{
			return ["manifest must be a JSON object"];
		}
		var keys = root.EnumerateObject().Select(p => p.Name).ToHashSet();
		errors.AddRange(keys.Except(TopKeys).Order().Select(k => $"unknown field: {k}"));
		errors.AddRange(TopKeys.Except(["changelog"]).Except(keys).Order().Select(k => $"missing field: {k}"));
		if (!(Get(root, "schemaVersion") is { ValueKind: JsonValueKind.Number } sv && sv.TryGetInt32(out var v) && v == SchemaVersion))
		{
			errors.Add($"schemaVersion must be {SchemaVersion}");
		}
		if (Str(root, "modId") != ModId)
		{
			errors.Add($"modId must be '{ModId}'");
		}
		Check(root, "version", VersionRe(), errors);
		Check(root, "fabricLoader", LoaderRe(), errors);
		Check(root, "releasedAt", TimeRe(), errors);
		if (keys.Contains("minecraft") && Str(root, "minecraft") is not { Length: > 0 and <= 32 })
		{
			errors.Add("minecraft must be a non-empty string");
		}
		if (keys.Contains("changelog") && Str(root, "changelog") is not { Length: <= 20000 })
		{
			errors.Add("changelog must be a string of at most 20000 characters");
		}
		if (Get(root, "files") is { } files)
		{
			if (files.ValueKind != JsonValueKind.Array || files.GetArrayLength() is < 1 or > 64)
			{
				errors.Add("files must be a list of 1-64 entries");
			}
			else
			{
				ValidateFiles(files, errors);
			}
		}
		return errors;
	}

	static void ValidateFiles(JsonElement files, List<string> errors)
	{
		var names = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
		int mods = 0;
		int index = 0;
		foreach (var entry in files.EnumerateArray())
		{
			string where = $"files[{index++}]";
			if (entry.ValueKind != JsonValueKind.Object)
			{
				errors.Add($"{where} must be an object");
				continue;
			}
			var keys = entry.EnumerateObject().Select(p => p.Name).ToHashSet();
			errors.AddRange(keys.Except(FileKeys).Order().Select(k => $"{where}: unknown field {k}"));
			errors.AddRange(FileKeys.Except(keys).Order().Select(k => $"{where}: missing field {k}"));
			string? type = Str(entry, "type");
			if (type is not ("mod" or "dependency"))
			{
				errors.Add($"{where}: type must be 'mod' or 'dependency'");
			}
			if (type == "mod")
			{
				mods++;
			}
			string? name = Str(entry, "name");
			if (!IsSafeFileName(name))
			{
				errors.Add($"{where}: name must be a plain .jar file name without path characters: {name}");
			}
			else if (!names.Add(name!))
			{
				errors.Add($"{where}: duplicate name {name}");
			}
			string? url = Str(entry, "url");
			if (!IsHttps(url))
			{
				errors.Add($"{where}: url must be https:// without spaces");
			}
			if (Str(entry, "sha256") is not { } sha || !ShaRe().IsMatch(sha))
			{
				errors.Add($"{where}: sha256 must be 64 lowercase hex characters");
			}
			if (!(Get(entry, "size") is { ValueKind: JsonValueKind.Number } s && s.TryGetInt64(out var size) && size is > 0 and <= MaxSize))
			{
				errors.Add($"{where}: size must be an integer between 1 and {MaxSize}");
			}
			if (Get(entry, "required") is not { ValueKind: JsonValueKind.True or JsonValueKind.False })
			{
				errors.Add($"{where}: required must be a boolean");
			}
		}
		if (mods != 1)
		{
			errors.Add($"exactly one file must have type 'mod' (found {mods})");
		}
	}

	public static bool IsSafeFileName(string? name) => name is not null && NameRe().IsMatch(name) && !name.Contains("..");

	public static bool IsHttps(string? url) => url is { Length: <= 2048 } && url.StartsWith("https://", StringComparison.Ordinal)
			&& !SpaceRe().IsMatch(url) && Uri.TryCreate(url, UriKind.Absolute, out var uri) && uri.Scheme == Uri.UriSchemeHttps;

	/// <summary>모드의 VersionCheck와 같은 규칙: MAJOR.MINOR가 같으면 접속 호환.</summary>
	public static bool Compatible(string a, string b)
	{
		string[] x = a.Split('.', '+', '-');
		string[] y = b.Split('.', '+', '-');
		return x.Length >= 2 && y.Length >= 2 && x[0] == y[0] && x[1] == y[1] && x[0].All(char.IsAsciiDigit) && x[1].All(char.IsAsciiDigit);
	}

	static JsonElement? Get(JsonElement obj, string key) => obj.TryGetProperty(key, out var value) ? value : null;

	static string? Str(JsonElement obj, string key) => Get(obj, key) is { ValueKind: JsonValueKind.String } v ? v.GetString() : null;

	static void Check(JsonElement root, string key, Regex pattern, List<string> errors)
	{
		if (Get(root, key) is not null && (Str(root, key) is not { } value || !pattern.IsMatch(value)))
		{
			errors.Add($"{key} has an invalid format");
		}
	}
}
