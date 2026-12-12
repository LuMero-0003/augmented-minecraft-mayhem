# 스킬 월드 이펙트 텍스처 생성기(System.Drawing, 추가 설치 없음). 결과는 리소스에 커밋한다.
# 실행: powershell -File tools/gen_fx_textures.ps1   (mod 폴더 기준)
# PowerShell 5.1이 읽으므로 이 파일은 UTF-8 BOM을 유지할 것(없으면 한글 주석에서 코드를 잘못 읽는다).
# 주의: [Math]::Min(1, $x)는 정수 오버로드로 $x를 반올림한다. 실수는 1.0으로 쓴다.
# 가산 혼합(eyes 렌더 타입)용 텍스처는 RGB에 세기를 미리 곱한다(Premul). 반투명(entityTranslucentEmissive)용은 색은 그대로, 세기는 알파.
Add-Type -AssemblyName System.Drawing
$out = Join-Path $PSScriptRoot "..\src\main\resources\assets\mayhem\textures\fx"
New-Item -ItemType Directory -Force $out | Out-Null
$TAU = [Math]::PI * 2

function Clamp01([double]$x) { [Math]::Max(0.0, [Math]::Min(1.0, $x)) }
function Lerp([double]$a, [double]$b, [double]$t) { $a + ($b - $a) * $t }

function New-Tex([int]$w, [int]$h) { New-Object System.Drawing.Bitmap($w, $h, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb) }

# 세기 i(0~1)와 색으로 한 픽셀. premul이면 RGB에 i를 곱한다.
function Set-Px($bmp, [int]$x, [int]$y, [double]$i, [double]$r, [double]$g, [double]$b, [bool]$premul) {
	$i = Clamp01 $i
	if ($premul) { $r *= $i; $g *= $i; $b *= $i }
	$bmp.SetPixel($x, $y, [System.Drawing.Color]::FromArgb([int](255 * $i), [int][Math]::Min(255, $r), [int][Math]::Min(255, $g), [int][Math]::Min(255, $b)))
}

function Save-Tex($bmp, [string]$name, [bool]$clamp = $false) {
	$path = Join-Path $out $name
	$bmp.Save($path, [System.Drawing.Imaging.ImageFormat]::Png)
	# 선형 필터(blur): 크게 확대돼도 픽셀 계단이 보이지 않게. 둘레를 감싸는 텍스처는 반복(clamp 끔), 가장자리가 비는 텍스처는 clamp
	$meta = if ($clamp) { "{`"texture`":{`"blur`":true,`"clamp`":true}}" } else { "{`"texture`":{`"blur`":true}}" }
	[IO.File]::WriteAllText("$path.mcmeta", $meta + "`n", (New-Object Text.UTF8Encoding $false))
	$bmp.Dispose()
	"generated $path"
}

# --- slash_swirl.png (회전 베기): 가로 = 원호 방향(왼쪽 = 머리), 세로 = 띠 폭(0 안쪽 → 1 바깥). 가산 혼합.
$bmp = New-Tex 512 128
for ($x = 0; $x -lt 512; $x++) {
	$u = $x / 511
	for ($y = 0; $y -lt 128; $y++) {
		$v = $y / 127
		# 띠 단면: 바깥쪽에 치우친 밝은 칼날 + 넓고 은은한 빛
		$core = [Math]::Exp(-[Math]::Pow(($v - 0.64) / 0.16, 2))
		$glow = [Math]::Exp(-[Math]::Pow(($v - 0.55) / 0.33, 2)) * 0.75
		# 원호 방향 바람결 줄무늬: 단면 위치마다 조금씩 어긋난 가는 선
		$streak = 0.55 + 0.45 * [Math]::Sin($u * 38 + [Math]::Sin($v * 9.0) * 2.2) * [Math]::Sin($u * 11 + $v * 23)
		$wisp = [Math]::Pow([Math]::Abs([Math]::Sin($v * 31 + $u * 6)), 14) * 0.35
		$i = Clamp01 ($core + $glow * $streak + $wisp * $glow * 2)
		# 색: 붉은 주황 → 주황 → 밝은 살구색(가운데만)
		if ($i -lt 0.6) {
			$k = $i / 0.6
			$r = 255; $g = 35 + 65 * $k; $b = 5
		} else {
			$k = ($i - 0.6) / 0.4
			$r = 255; $g = 100 + 110 * $k; $b = 5 + 120 * $k * $k
		}
		Set-Px $bmp $x $y $i $r $g $b $true
	}
}
Save-Tex $bmp "slash_swirl.png" $true

# --- shock_ring.png (충격파 링): 가로 = 둘레(이음새 없음), 세로 = 0 안쪽(꼬리) → 1 바깥(앞쪽 테두리). 가산 혼합.
$bmp = New-Tex 1024 64
for ($x = 0; $x -lt 1024; $x++) {
	$u = $x / 1024
	for ($y = 0; $y -lt 64; $y++) {
		$v = $y / 63
		$edge = [Math]::Exp(-[Math]::Pow(($v - 0.88) / 0.06, 2))
		$trail = [Math]::Pow($v, 2.2) * 0.55 * (0.7 + 0.3 * [Math]::Sin($u * $TAU * 24 + $v * 5))
		$i = Clamp01 ($edge + $trail)
		# 앞쪽 테두리 = 크림색 흰빛, 꼬리 = 호박색
		$k = $edge / [Math]::Max(0.001, $edge + $trail)
		Set-Px $bmp $x $y $i 255 (Lerp 170 245 $k) (Lerp 90 225 $k) $true
	}
}
Save-Tex $bmp "shock_ring.png"

# --- ground_crack.png (충격파 바닥 균열): 가운데 = 시전 위치, 방사형으로 갈라진 금. 틈은 주황 발광. 가산 혼합.
$size = 512
$bmp = New-Tex $size $size
$gfx = [System.Drawing.Graphics]::FromImage($bmp)
$gfx.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$gfx.Clear([System.Drawing.Color]::FromArgb(0, 0, 0, 0))
$rand = New-Object System.Random 7
$pens = @(
	(New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(45, 255, 110, 25), 26)),
	(New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(80, 255, 125, 35), 12)),
	(New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(170, 255, 150, 50), 6)),
	(New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(255, 255, 230, 170), 2.4))
)
foreach ($p in $pens) { $p.StartCap = 'Round'; $p.EndCap = 'Round'; $p.LineJoin = 'Round' }
$c = $size / 2
function Add-Crack($pts, [double]$x, [double]$y, [double]$angle, [double]$maxR, [int]$depth) {
	$line = New-Object System.Collections.Generic.List[System.Drawing.PointF]
	$line.Add((New-Object System.Drawing.PointF([float]$x, [float]$y)))
	while ($true) {
		$angle += ($rand.NextDouble() - 0.5) * 0.7
		$step = 12 + $rand.NextDouble() * 12
		$x += [Math]::Cos($angle) * $step
		$y += [Math]::Sin($angle) * $step
		$line.Add((New-Object System.Drawing.PointF([float]$x, [float]$y)))
		$r = [Math]::Sqrt(($x - $c) * ($x - $c) + ($y - $c) * ($y - $c))
		if ($r -gt $maxR) { break }
		if ($depth -lt 3 -and $rand.NextDouble() -lt 0.2) {
			$side = if ($rand.NextDouble() -lt 0.5) { -1 } else { 1 }
			Add-Crack $pts $x $y ($angle + $side * (0.5 + $rand.NextDouble() * 0.5)) ($r + ($maxR - $r) * (0.3 + $rand.NextDouble() * 0.4)) ($depth + 1)
		}
	}
	$pts.Add($line.ToArray())
}
$cracks = New-Object System.Collections.Generic.List[object]
$branches = 17
for ($k = 0; $k -lt $branches; $k++) {
	$a = $TAU * $k / $branches + ($rand.NextDouble() - 0.5) * 0.4
	Add-Crack $cracks ($c + [Math]::Cos($a) * 12) ($c + [Math]::Sin($a) * 12) $a (($size / 2 - 16) * (0.7 + 0.3 * $rand.NextDouble())) 0
}
foreach ($p in $pens) { foreach ($line in $cracks) { $gfx.DrawLines($p, $line) } }
$gfx.Dispose()
foreach ($p in $pens) { $p.Dispose() }
# 가산 혼합용으로 RGB에 알파를 곱하고, 가장자리로 갈수록 흐리게. 가운데는 은은하게 달아오른다
for ($x = 0; $x -lt $size; $x++) {
	for ($y = 0; $y -lt $size; $y++) {
		$px = $bmp.GetPixel($x, $y)
		$d = [Math]::Sqrt(($x - $c) * ($x - $c) + ($y - $c) * ($y - $c)) / ($size / 2)
		# 가운데 달아오름 + 바닥 전체에 옅은 호박빛(빈 공간 채움, 가장자리로 흐려짐)
		$haze = 0.22 * (1 - [Math]::Pow([Math]::Min(1.0, $d), 2)) * (0.75 + 0.25 * [Math]::Sin([Math]::Atan2($y - $c, $x - $c) * 9 + $d * 14))
		$heat = [Math]::Exp(-$d * $d * 30) * 0.7 + $haze
		$i = Clamp01 (($px.A / 255.0) * (1 - [Math]::Pow([Math]::Min(1.0, $d), 3)) + $heat)
		$r = if ($px.A -gt 0) { $px.R } else { 255 }
		$g = if ($px.A -gt 0) { $px.G } else { 140 }
		$b = if ($px.A -gt 0) { $px.B } else { 40 }
		Set-Px $bmp $x $y $i $r $g $b $true
	}
}
Save-Tex $bmp "ground_crack.png" $true

# --- dust_wall.png (충격파 먼지 벽): 가로 = 둘레(이음새 없음), 세로 = 0 아래 → 1 위. 반투명(색 그대로, 세기 = 알파).
$bmp = New-Tex 256 128
for ($x = 0; $x -lt 256; $x++) {
	$u = $x / 256
	for ($y = 0; $y -lt 128; $y++) {
		$v = 1 - $y / 127
		$n = 0.5 + 0.25 * [Math]::Sin($TAU * 3 * $u + $v * 4) + 0.2 * [Math]::Sin($TAU * 7 * $u - $v * 6 + 1.3) + 0.12 * [Math]::Sin($TAU * 13 * $u + $v * 9 + 2.1)
		$i = [Math]::Pow((Clamp01 $n), 1.2) * [Math]::Pow(1 - $v, 1.2) * [Math]::Min(1.0, $v * 10 + 0.3)
		Set-Px $bmp $x $y ($i * 1.15) 205 190 165 $false
	}
}
Save-Tex $bmp "dust_wall.png"

# --- breath_flame.png (드래곤 브레스 바깥 원뿔의 불꽃 덩어리): 가로 = 둘레(이음새 없음), 세로 = 덩어리 진행 방향(0 입 쪽 → 1 앞).
# 보라 → 자홍 → 분홍빛 흰색. 가산 혼합.
$bmp = New-Tex 256 512
for ($x = 0; $x -lt 256; $x++) {
	$u = $x / 256
	for ($y = 0; $y -lt 512; $y++) {
		$v = $y / 511
		# 둘레 방향으로 비튼 물결(이음새 없음)이라 줄무늬가 덜 규칙적으로 보인다
		$w = 0.15 * [Math]::Sin($TAU * 3 * $u + $v * 5)
		$n = 0.5 + 0.22 * [Math]::Sin($TAU * 2 * $u + $w * $TAU + $v * 9) + 0.16 * [Math]::Sin($TAU * 5 * $u - $v * 15 + 2 + $w * 6) + 0.1 * [Math]::Sin($TAU * 11 * $u + $v * 27)
		$env = [Math]::Pow([Math]::Sin([Math]::PI * $v), 0.8)
		# 바닥값을 두어 무늬 사이도 비지 않게
		$i = Clamp01 ((0.3 + ($n - 0.1) * 1.3) * $env)
		if ($i -lt 0.5) { $k = $i / 0.5; $r = Lerp 110 225 $k; $g = Lerp 20 70 $k; $b = Lerp 170 235 $k }
		else { $k = ($i - 0.5) / 0.5; $r = Lerp 225 255 $k; $g = Lerp 70 210 $k; $b = Lerp 235 255 $k }
		Set-Px $bmp $x $y $i $r $g $b $true
	}
}
Save-Tex $bmp "breath_flame.png"

# --- breath_core.png (드래곤 브레스 안쪽 심지): 가로 = 둘레, 세로 = 0 입 → 1 끝. 입 쪽이 가장 밝다. 가산 혼합.
$bmp = New-Tex 64 128
for ($x = 0; $x -lt 64; $x++) {
	$u = $x / 64
	for ($y = 0; $y -lt 128; $y++) {
		$v = $y / 127
		$i = [Math]::Pow(1 - $v, 1.3) * (0.75 + 0.25 * [Math]::Sin($TAU * 3 * $u + $v * 9))
		Set-Px $bmp $x $y $i 255 (Lerp 225 120 $v) 255 $true
	}
}
Save-Tex $bmp "breath_core.png"

# --- fx_glow.png (둥근 빛, 입 앞 발광 등): 가운데가 가장 밝은 원. 분홍빛 흰색. 가산 혼합.
$bmp = New-Tex 128 128
for ($x = 0; $x -lt 128; $x++) {
	for ($y = 0; $y -lt 128; $y++) {
		$d = [Math]::Sqrt(($x - 63.5) * ($x - 63.5) + ($y - 63.5) * ($y - 63.5)) / 64
		$i = [Math]::Exp(-$d * $d * 5) * (1 - [Math]::Min(1.0, $d))
		Set-Px $bmp $x $y $i 255 190 255 $true
	}
}
Save-Tex $bmp "fx_glow.png" $true

# --- crit_star.png (치명타 별 불꽃): 가운데 흰 심 + 8갈래 뾰족한 빛줄기(가로·세로 4개는 길고 대각선 4개는 짧다). 끝으로 갈수록 진홍. 가산 혼합.
$bmp = New-Tex 256 256
for ($x = 0; $x -lt 256; $x++) {
	for ($y = 0; $y -lt 256; $y++) {
		$dx = ($x - 127.5) / 128; $dy = ($y - 127.5) / 128
		$d = [Math]::Sqrt($dx * $dx + $dy * $dy)
		$th = [Math]::Atan2($dy, $dx)
		$ray = 0.0
		for ($k = 0; $k -lt 8; $k++) {
			$len = if ($k % 2 -eq 0) { 0.98 } else { 0.58 }
			$delta = $th - $k * $TAU / 8
			$along = $d * [Math]::Cos($delta)
			if ($along -le 0 -or $along -ge $len) { continue }
			$perp = [Math]::Abs($d * [Math]::Sin($delta))
			$w = 0.075 * (1 - $along / $len) + 0.004
			$ray = [Math]::Max($ray, [Math]::Exp(-[Math]::Pow($perp / $w, 2)) * [Math]::Pow(1 - $along / $len, 0.45))
		}
		$core = [Math]::Exp(-[Math]::Pow($d / 0.13, 2))
		$halo = [Math]::Exp(-[Math]::Pow($d / 0.38, 2)) * 0.32 * (1 - [Math]::Min(1.0, $d))
		$i = Clamp01 ($ray + $core + $halo)
		# 흰색(가운데) → 진홍(끝)
		$k2 = Clamp01 (1 - $d * 1.7 + $core)
		Set-Px $bmp $x $y $i 255 (Lerp 30 245 $k2) (Lerp 45 235 $k2) $true
	}
}
Save-Tex $bmp "crit_star.png" $true

# --- crit_slash.png (치명타 X자 베기·불똥 줄기): 가로 = 길이(양 끝 뾰족), 세로 = 폭. 흰 심지 + 진홍 테두리. 가산 혼합.
$bmp = New-Tex 512 64
for ($x = 0; $x -lt 512; $x++) {
	$u = $x / 511
	$t = [Math]::Pow([Math]::Sin([Math]::PI * $u), 0.7)
	for ($y = 0; $y -lt 64; $y++) {
		$v = ($y - 31.5) / 32
		$core = [Math]::Exp(-[Math]::Pow($v / (0.16 * $t + 0.001), 2))
		$glow = [Math]::Exp(-[Math]::Pow($v / (0.55 * $t + 0.001), 2)) * 0.75
		$i = Clamp01 ($core + $glow)
		$k = $core / [Math]::Max(0.001, $core + $glow)
		Set-Px $bmp $x $y $i 255 (Lerp 25 250 $k) (Lerp 40 245 $k) $true
	}
}
Save-Tex $bmp "crit_slash.png" $true

# --- crit_ring.png (치명타 고리): 가는 고리 + 안쪽 옅은 빛. 분홍빛 진홍. 가산 혼합.
$bmp = New-Tex 256 256
for ($x = 0; $x -lt 256; $x++) {
	for ($y = 0; $y -lt 256; $y++) {
		$d = [Math]::Sqrt(($x - 127.5) * ($x - 127.5) + ($y - 127.5) * ($y - 127.5)) / 128
		$ring = [Math]::Exp(-[Math]::Pow(($d - 0.88) / 0.045, 2))
		$inner = [Math]::Pow([Math]::Min(1.0, $d / 0.88), 3) * 0.22 * [Math]::Max(0.0, 1 - [Math]::Max(0.0, $d - 0.88) * 20)
		$i = Clamp01 ($ring + $inner)
		$k = $ring / [Math]::Max(0.001, $ring + $inner)
		Set-Px $bmp $x $y $i 255 (Lerp 40 200 $k) (Lerp 60 200 $k) $true
	}
}
Save-Tex $bmp "crit_ring.png" $true