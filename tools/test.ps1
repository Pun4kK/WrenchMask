param([string]$Jdk = $env:JAVA_HOME)
$ErrorActionPreference = 'Stop'
if (!$Jdk) { throw 'Set JAVA_HOME or pass -Jdk.' }
$repo = Split-Path $PSScriptRoot -Parent
$classes = Join-Path $repo 'tests/build'
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$javaSource = Join-Path $repo 'android/java/org/wrenchmask/app'
& "$Jdk/bin/javac.exe" -encoding UTF-8 -d $classes `
    "$repo/tests/RecoveryCheck.java" "$repo/tests/RemoteCountersCheck.java" `
    "$javaSource/Protocol.java" "$javaSource/Faces.java" "$javaSource/RemoteCounters.java"
if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed.' }
foreach ($test in @('RecoveryCheck', 'org.wrenchmask.app.RemoteCountersCheck')) {
    & "$Jdk/bin/java.exe" -cp $classes $test
    if ($LASTEXITCODE -ne 0) { throw "Test failed: $test" }
}
