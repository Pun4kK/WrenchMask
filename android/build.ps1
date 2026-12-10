param(
    [string]$Sdk = $env:ANDROID_SDK_ROOT,
    [string]$Jdk = $env:JAVA_HOME,
    [string]$KeyStore,
    [string]$StorePass = 'local-development-only',
    [string]$KeyAlias = 'wrenchmask',
    [string]$BuildTools,
    [string]$PlatformJar
)
$ErrorActionPreference = 'Stop'
if (!$Sdk -or !$Jdk) { throw 'Set ANDROID_SDK_ROOT and JAVA_HOME or pass -Sdk and -Jdk.' }
$sourceDir = $PSScriptRoot
$buildDir = Join-Path $sourceDir 'build'
$toolsDir = if ($BuildTools) { $BuildTools } else { Join-Path $Sdk 'build-tools\36.0.0' }
$androidJar = if ($PlatformJar) { $PlatformJar } else { Join-Path $Sdk 'platforms\android-36\android.jar' }
New-Item -ItemType Directory -Path "$buildDir\classes","$buildDir\dex" -Force | Out-Null
function Run-Checked([string]$program, [string[]]$arguments) {
    & $program @arguments
    if ($LASTEXITCODE -ne 0) { throw "$program failed: $LASTEXITCODE" }
}
Run-Checked "$toolsDir\aapt2.exe" @('compile','--dir',"$sourceDir\res",'-o',"$buildDir\resources.zip")
Run-Checked "$toolsDir\aapt2.exe" @('link','-o',"$buildDir\unsigned.apk",'-I',$androidJar,'--manifest',"$sourceDir\AndroidManifest.xml",'--min-sdk-version','23','--target-sdk-version','36','--version-code','32','--version-name','0.5.1',"$buildDir\resources.zip")
$sources = @(Get-ChildItem "$sourceDir\java" -Recurse -Filter '*.java' | Select-Object -ExpandProperty FullName)
Run-Checked "$Jdk\bin\javac.exe" (@('-encoding','UTF-8','--release','8','-classpath',$androidJar,'-d',"$buildDir\classes") + $sources)
$env:JAVA_HOME = $Jdk
$classes = @(Get-ChildItem "$buildDir\classes" -Recurse -Filter '*.class' | Select-Object -ExpandProperty FullName)
Run-Checked "$toolsDir\d8.bat" (@('--lib',$androidJar,'--min-api','23','--output',"$buildDir\dex") + $classes)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open("$buildDir\unsigned.apk",'Update')
try { [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,"$buildDir\dex\classes.dex",'classes.dex') | Out-Null } finally { $zip.Dispose() }
Run-Checked "$toolsDir\zipalign.exe" @('-f','-p','4',"$buildDir\unsigned.apk","$buildDir\aligned.apk")
if (!$KeyStore) { $KeyStore = "$buildDir\local-development.p12" }
if (!(Test-Path -LiteralPath $KeyStore)) {
    Run-Checked "$Jdk\bin\keytool.exe" @('-genkeypair','-keystore',$KeyStore,'-storetype','PKCS12','-storepass',$StorePass,'-keypass',$StorePass,'-alias',$KeyAlias,'-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=WrenchMask Personal Test')
}
$artifactDir = Join-Path (Split-Path $sourceDir -Parent) 'artifacts'
New-Item -ItemType Directory -Path $artifactDir -Force | Out-Null
$outputApk = Join-Path $artifactDir 'WrenchMask-0.5.1.apk'
Run-Checked "$toolsDir\apksigner.bat" @('sign','--ks',$KeyStore,'--ks-key-alias',$KeyAlias,'--ks-pass',"pass:$StorePass",'--key-pass',"pass:$StorePass",'--out',$outputApk,"$buildDir\aligned.apk")
Run-Checked "$toolsDir\apksigner.bat" @('verify','--verbose',$outputApk)
Write-Output "Built $outputApk"
