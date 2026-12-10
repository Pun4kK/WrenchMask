Add-Type -AssemblyName System.Drawing
$bmp = New-Object System.Drawing.Bitmap 1200,1460
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.Clear([System.Drawing.Color]::White)
$g.SmoothingMode = 'AntiAlias'
$font = New-Object System.Drawing.Font 'Arial',22
$small = New-Object System.Drawing.Font 'Arial',17
$title = New-Object System.Drawing.Font 'Arial',30,([System.Drawing.FontStyle]::Bold)
$black = [System.Drawing.Brushes]::Black
$blue = New-Object System.Drawing.Pen ([System.Drawing.Color]::RoyalBlue),4
$ground = New-Object System.Drawing.Pen ([System.Drawing.Color]::DarkSlateGray),5
function Txt($s,$x,$y) { $g.DrawString($s,$font,$black,$x,$y) }
$g.DrawString('ПУЛЬТ: 6 КНОПОК → XIAO ESP32-C3',$title,$black,35,25)
Txt 'Питание: повербанк → USB-C. При пайке USB отключён.' 35 90
$g.DrawString('Вид платы: металлический экран к тебе, USB сверху.',$small,$black,35,145)
$g.FillRectangle([System.Drawing.Brushes]::AliceBlue,430,205,340,380)
$g.DrawRectangle($ground,430,205,340,380)
$g.FillRectangle([System.Drawing.Brushes]::LightGray,550,175,100,55)
Txt 'USB' 562 180
$left = @('D0 — не трогаем','D1','D2','D3','D4','D5','D6')
$right = @('5V — не трогаем','GND','3V3 — не трогаем','D10','D9 — не трогаем','D8 — не трогаем','D7')
for($i=0;$i -lt 7;$i++) {
 $y=245+$i*47
 $g.DrawEllipse($ground,420,$y,16,16); $g.DrawEllipse($ground,764,$y,16,16)
 $g.DrawString($left[$i],$small,$black,175,$y-5)
 $g.DrawString($right[$i],$small,$black,800,$y-5)
}
Txt 'Кнопка: два вывода, полярности нет' 35 630
$pins=@('D1 / GPIO3','D2 / GPIO4','D3 / GPIO5','D4 / GPIO6','D5 / GPIO7','D6 / GPIO21','D7 / GPIO20','D10 / GPIO10')
$g.DrawLine($ground,1020,725,1020,1265)
for($i=0;$i -lt 6;$i++) {
 $y=745+$i*68
 Txt ('К'+($i+1)) 45 ($y-20)
 Txt $pins[$i] 140 ($y-20)
 $g.DrawLine($blue,360,$y,550,$y)
 $g.DrawEllipse($blue,550,($y-7),14,14)
 $g.DrawEllipse($blue,690,($y-7),14,14)
 $g.DrawLine($blue,557,($y-22),685,($y-42))
 $g.DrawLine($ground,704,$y,1020,$y)
 $g.FillEllipse([System.Drawing.Brushes]::DarkSlateGray,1014,($y-6),12,12)
}
Txt 'Общий провод → GND платы' 650 1280
$g.DrawString('BAT не подключаем. К1–К6 — твои метки на кнопках.',$small,$black,35,1240)
$g.DrawString('При нажатии кнопка соединяет свой вход с GND.',$small,$black,35,1340)
$g.DrawString('В прошивке: INPUT_PULLUP. К 3V3 и 5V кнопки не подключать.',$small,$black,35,1380)
$bmp.Save((Join-Path $PSScriptRoot 'remote-six-usb-wiring.png'),[System.Drawing.Imaging.ImageFormat]::Png)
$g.Dispose(); $bmp.Dispose()

