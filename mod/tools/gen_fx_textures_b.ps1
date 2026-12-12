# 스킬 월드 이펙트 텍스처 2차(2026-12-13 새 스킬: 눈보라·빙결 지대·메테오·음파 폭발·치유의 종·신성의 의지·시간 역행·갈고리).
# 기존 텍스처(gen_fx_textures.ps1)는 다시 만들지 않는다. 실행: powershell -File tools/gen_fx_textures_b.ps1 (mod 폴더 기준)
# UTF-8 BOM 유지(PowerShell 5.1). 가산 혼합 텍스처는 RGB에 세기를 미리 곱한다.
Add-Type -AssemblyName System.Drawing
$out = Join-Path $PSScriptRoot "..\src\main\resources\assets\mayhem\textures\fx"
New-Item -ItemType Directory -Force $out | Out-Null
$TAU = [Math]::PI * 2

function Clamp01([double]$x) { [Math]::Max(0.0, [Math]::Min(1.0, $x)) }
function Lerp([double]$a, [double]$b, [double]$t) { $a + ($b - $a) * $t }
function New-Tex([int]$w, [int]$h) { New-Object System.Drawing.Bitmap($w, $h, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb) }
function Set-Px($bmp, [int]$x, [int]$y, [double]$i, [double]$r, [double]$g, [double]$b, [bool]$premul) {
	$i = Clamp01 $i
	if ($premul) { $r *= $i; $g *= $i; $b *= $i }
	$bmp.SetPixel($x, $y, [System.Drawing.Color]::FromArgb([int](255 * $i), [int][Math]::Min(255, $r), [int][Math]::Min(255, $g), [int][Math]::Min(255, $b)))
}
function Save-Tex($bmp, [string]$name, [bool]$clamp = $false) {
	$path = Join-Path $out $name
	$bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
	$meta = if ($clamp) { "{`"texture`":{`"blur`":true,`"clamp`":true}}" } else { "{`"texture`":{`"blur`":true}}" }
	[IO.File]::WriteAllText("$path.mcmeta", $meta + "`n", (New-Object Text.UTF8Encoding $false))
	$bmp.Dispose()
	"generated $path"
}

# 고리 텍스처 공통: 가로 = 둘레(이음새 없음), 세로 = 0 안쪽(꼬리) → 1 바깥(앞쪽 테두리). 가산 혼합.
function New-Ring([string]$name, $edgeRgb, $trailRgb, [int]$waves) {
	$bmp = New-Tex 512 48
	for ($x = 0; $x -lt 512; $x++) {
		$u = $x / 512
		for ($y = 0; $y -lt 48; $y++) {
			$v = $y / 47
			$edge = [Math]::Exp(-[Math]::Pow(($v - 0.86) / 0.07, 2))
			$trail = [Math]::Pow($v, 2.0) * 0.5 * (0.7 + 0.3 * [Math]::Sin($u * $TAU * $waves + $v * 6))
			$i = Clamp01 ($edge + $trail + 0.04)
			$k = $edge / [Math]::Max(0.001, $edge + $trail)
			Set-Px $bmp $x $y $i (Lerp $trailRgb[0] $edgeRgb[0] $k) (Lerp $trailRgb[1] $edgeRgb[1] $k) (Lerp $trailRgb[2] $edgeRgb[2] $k) $true
		}
	}
	Save-Tex $bmp $name
}

New-Ring "frost_ring.png" @(235, 252, 255) @(90, 190, 255) 20
New-Ring "sonic_ring.png" @(200, 255, 250) @(20, 120, 140) 32
New-Ring "gold_ring.png" @(255, 248, 200) @(255, 180, 40) 16
New-Ring "rewind_ring.png" @(240, 210, 255) @(150, 60, 255) 24

# --- frost_ground.png (빙결 바닥): 원판 위 평면 좌표. 가운데부터 뻗는 서리 결정(6갈래 가지) + 옅은 얼음 채움, 가장자리로 사라짐. 가산 혼합.
$N = 256
$bmp = New-Tex $N $N
$rand = New-Object System.Random 1213
$branches = @()
for ($k = 0; $k -lt 18; $k++) { $branches += @{ a = $k * $TAU / 18 + $rand.NextDouble() * 0.2; len = 0.55 + $rand.NextDouble() * 0.4 } }
for ($x = 0; $x -lt $N; $x++) {
	for ($y = 0; $y -lt $N; $y++) {
		$px = ($x / ($N - 1)) * 2 - 1
		$py = ($y / ($N - 1)) * 2 - 1
		$r = [Math]::Sqrt($px * $px + $py * $py)
		if ($r -gt 1) { Set-Px $bmp $x $y 0 0 0 0 $true; continue }
		$a = [Math]::Atan2($py, $px)
		$best = 0.0
		foreach ($b in $branches) {
			if ($r -gt $b.len) { continue }
			$d = [Math]::Abs([Math]::IEEERemainder($a - $b.a, $TAU)) * $r
			$best = [Math]::Max($best, [Math]::Exp(-[Math]::Pow($d / 0.012, 2)) * (1 - $r / $b.len * 0.6))
			# 곁가지(60도)
			$side = [Math]::Abs([Math]::Sin(($r * 22) % $TAU)) -gt 0.97
			if ($side) { $best = [Math]::Max($best, [Math]::Exp(-[Math]::Pow($d / 0.03, 2)) * 0.5) }
		}
		$fill = 0.16 + 0.08 * [Math]::Sin($px * 31 + [Math]::Sin($py * 17) * 2) * [Math]::Sin($py * 27)
		$edgeFade = Clamp01 ((1 - $r) / 0.15)
		$i = Clamp01 (($best + $fill) * $edgeFade)
		Set-Px $bmp $x $y $i (Lerp 120 240 $best) (Lerp 200 252 $best) 255 $true
	}
}
Save-Tex $bmp "frost_ground.png" $true

# --- snow_swirl.png (눈보라 소용돌이 띠): 가로 = 원호 방향(왼쪽 = 머리), 세로 = 띠 폭. 흰 바람결 + 눈송이 점. 가산 혼합.
$bmp = New-Tex 512 96
$rand = New-Object System.Random 77
$flakes = @(); for ($k = 0; $k -lt 140; $k++) { $flakes += @{ x = $rand.Next(512); y = $rand.Next(96) } }
for ($x = 0; $x -lt 512; $x++) {
	$u = $x / 511
	for ($y = 0; $y -lt 96; $y++) {
		$v = $y / 95
		$band = [Math]::Exp(-[Math]::Pow(($v - 0.5) / 0.3, 2))
		$streak = 0.4 + 0.6 * [Math]::Pow([Math]::Abs([Math]::Sin($v * 19 + $u * 9 + [Math]::Sin($u * 23) * 1.5)), 6)
		$i = Clamp01 ($band * $streak * 0.75 + 0.03)
		Set-Px $bmp $x $y $i 220 240 255 $true
	}
}
foreach ($f in $flakes) {
	for ($dx = -1; $dx -le 1; $dx++) { for ($dy = -1; $dy -le 1; $dy++) {
		$x = ($f.x + $dx + 512) % 512; $y = [Math]::Min(95, [Math]::Max(0, $f.y + $dy))
		$i = if ($dx -eq 0 -and $dy -eq 0) { 1.0 } else { 0.45 }
		Set-Px $bmp $x $y $i 255 255 255 $true
	} }
}
Save-Tex $bmp "snow_swirl.png" $true

# --- divine_shell.png (신성의 의지 보호막): 가로 = 둘레, 세로 = 위→아래. 금빛 육각 격자 + 옅은 막. 가산 혼합.
$bmp = New-Tex 256 128
for ($x = 0; $x -lt 256; $x++) {
	for ($y = 0; $y -lt 128; $y++) {
		$u = $x / 256 * 24; $v = $y / 128 * 12
		$row = [Math]::Floor($v)
		$uu = $u + ($row % 2) * 0.5
		$cx = $uu - [Math]::Floor($uu) - 0.5; $cy = $v - $row - 0.5
		$hex = [Math]::Max([Math]::Abs($cx) * 1.15 + [Math]::Abs($cy) * 0.6, [Math]::Abs($cy) * 1.2)
		$line = [Math]::Exp(-[Math]::Pow(($hex - 0.55) / 0.05, 2))
		$i = Clamp01 ($line * 0.9 + 0.12)
		Set-Px $bmp $x $y $i 255 (Lerp 190 245 $line) (Lerp 60 170 $line) $true
	}
}
Save-Tex $bmp "divine_shell.png"

# --- meteor_core.png (메테오 불덩이): 가운데 흰 심 + 주황·진홍 불꽃 가장자리(불규칙). 가산 혼합.
$bmp = New-Tex 128 128
for ($x = 0; $x -lt 128; $x++) {
	for ($y = 0; $y -lt 128; $y++) {
		$px = $x / 63.5 - 1; $py = $y / 63.5 - 1
		$r = [Math]::Sqrt($px * $px + $py * $py)
		$a = [Math]::Atan2($py, $px)
		$wob = 0.08 * [Math]::Sin($a * 7) + 0.05 * [Math]::Sin($a * 13 + 1)
		$i = Clamp01 ((1 - $r / (0.85 + $wob)) * 1.6)
		$hot = Clamp01 ((0.45 - $r) / 0.45)
		Set-Px $bmp $x $y $i 255 (Lerp 90 250 $hot) (Lerp 10 210 ($hot * $hot)) $true
	}
}
Save-Tex $bmp "meteor_core.png" $true

# --- grapple_rope.png (갈고리 밧줄): 가로 = 폭, 세로 = 길이(반복). 꼬인 갈색 밧줄. 불투명 부분만(컷아웃).
$bmp = New-Tex 16 64
for ($x = 0; $x -lt 16; $x++) {
	for ($y = 0; $y -lt 64; $y++) {
		if ($x -lt 4 -or $x -gt 11) { $bmp.SetPixel($x, $y, [System.Drawing.Color]::FromArgb(0, 0, 0, 0)); continue }
		$twist = [Math]::Sin(($x + $y * 0.9) * 0.9)
		$shade = 0.75 + 0.25 * $twist - [Math]::Abs($x - 7.5) * 0.04
		$bmp.SetPixel($x, $y, [System.Drawing.Color]::FromArgb(255, [int](150 * $shade), [int](108 * $shade), [int](62 * $shade)))
	}
}
$path = Join-Path $out "grapple_rope.png"; $bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png); $bmp.Dispose(); "generated $path"
