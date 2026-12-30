# Builds vivo 马达调校 (LibXposed API 102 module) without Gradle.
# Requirements: JDK 25 (or 17+), Android SDK build-tools 37.0.0, platform android-37.0.
param(
    [string]$ProjectRoot = $PSScriptRoot
)

$ErrorActionPreference = 'Continue'
if (Get-Variable PSNativeCommandUseErrorActionPreference -ErrorAction SilentlyContinue) {
    $PSNativeCommandUseErrorActionPreference = $false
}

$jdk = 'D:\DeepSeek\toolchain\jdk25'
$sdk = 'D:\DeepSeek\toolchain\sdk'
$bt = "$sdk\build-tools\37.0.0"
$androidJar = "$sdk\platforms\android-37.0\android.jar"
if (-not (Test-Path "$jdk\bin\javac.exe")) { throw "JDK not found: $jdk" }
if (-not (Test-Path "$bt\aapt2.exe")) { throw "build-tools not found: $bt" }
if (-not (Test-Path $androidJar)) { throw "android.jar not found: $androidJar" }
$env:JAVA_HOME = $jdk

$proj = $ProjectRoot
$build = "$proj\build"
$dist = "$proj\dist"
$libs = "$proj\libs"
$apiJar = "$libs\libxposed-api-102.0.0.jar"
$serviceJar = "$libs\libxposed-service-102.0.0.jar"
$interfaceJar = "$libs\libxposed-interface-102.0.0.jar"
$annotationJar = "$libs\annotation-jvm-1.10.0.jar"
$keystore = "$proj\tools\vivomotor.jks"
$py = 'D:\DeepSeek\work\venv\Scripts\python.exe'

function Assert-Ok([string]$what) {
    if ($LASTEXITCODE -ne 0) { throw "$what failed with exit code $LASTEXITCODE" }
}

if (Test-Path $build) {
    $resolvedBuild = (Resolve-Path $build).Path
    $resolvedProj = (Resolve-Path $proj).Path
    if ($resolvedBuild -ne (Join-Path $resolvedProj 'build')) { throw "unexpected build path: $resolvedBuild" }
    Remove-Item -Recurse -Force $resolvedBuild
}
New-Item -ItemType Directory -Force -Path $build, "$build\classes", "$build\stubs-classes", "$build\dex", "$build\gen", "$build\res", $dist | Out-Null

Write-Host '== aapt2 compile =='
& "$bt\aapt2.exe" compile --dir "$proj\src\main\res" -o "$build\res\compiled.zip" 2>&1 |
    Tee-Object "$build\aapt2-compile.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'aapt2 compile'

Write-Host '== javac =='
$stubSources = Get-ChildItem "$proj\stubs" -Recurse -Filter *.java | ForEach-Object { $_.FullName }
$stubSources | Set-Content "$build\stub-sources.txt" -Encoding ascii
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 11 -target 11 -Xlint:-options -proc:none `
    -d "$build\stubs-classes" -classpath "$androidJar" "@$build\stub-sources.txt" 2>&1 |
    Tee-Object "$build\stubs-javac.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'javac stubs'
& "$jdk\bin\jar.exe" --create --file "$build\stubs.jar" -C "$build\stubs-classes" . 2>&1 | Out-Null
Assert-Ok 'jar stubs'

# The hook sources compile against tiny compile-time stubs (stubs/), because android.jar omits
# hidden SDK classes (ExtPrebakedSegment, VibrationEffect.Composed, ...).  The stubs are never
# packaged into the APK and are resolved to the real framework classes at runtime in system_server.
$hookSources = @(
    "$proj\src\main\java\dev\dsh\vivomotor\TuningConfig.java",
    "$proj\src\main\java\dev\dsh\vivomotor\EffectTuner.java",
    "$proj\src\main\java\dev\dsh\vivomotor\MotorModule.java"
)
$hookSources | Set-Content "$build\hook-sources.txt" -Encoding ascii
$hookClasspath = "$build\stubs.jar;$androidJar;$apiJar;$serviceJar;$interfaceJar;$annotationJar"
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 11 -target 11 -Xlint:-options -proc:none `
    -d "$build\classes" -classpath $hookClasspath "@$build\hook-sources.txt" 2>&1 |
    Tee-Object "$build\javac-hook.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'javac hook'

# The UI only uses public SDK APIs.  android.jar comes first so it sees the real public VibrationEffect.
& "$jdk\bin\javac.exe" -encoding UTF-8 -source 11 -target 11 -Xlint:-options -proc:none `
    -d "$build\classes" -classpath "$androidJar;$build\classes;$annotationJar" `
    "$proj\src\main\java\dev\dsh\vivomotor\MainActivity.java" 2>&1 |
    Tee-Object "$build\javac-ui.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'javac ui'
$sources = @($hookSources + "$proj\src\main\java\dev\dsh\vivomotor\MainActivity.java")
$sources | Set-Content "$build\sources.txt" -Encoding ascii

Write-Host '== jar classes =='
& "$jdk\bin\jar.exe" --create --file "$build\classes.jar" -C "$build\classes" . 2>&1 |
    Tee-Object "$build\jar.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'jar classes'
if (-not (Test-Path "$build\classes.jar")) { throw 'classes.jar missing' }

Write-Host '== d8 =='
& "$bt\d8.bat" --release --min-api 31 --lib $androidJar `
    --classpath "$build\stubs.jar" --classpath $apiJar `
    --output "$build\dex" "$build\classes.jar" $serviceJar $interfaceJar 2>&1 |
    Tee-Object "$build\d8.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'd8'
if (-not (Test-Path "$build\dex\classes.dex")) { throw 'd8 produced no classes.dex' }

Write-Host '== aapt2 link =='
& "$bt\aapt2.exe" link -o "$build\base.apk" -I $androidJar `
    --manifest "$proj\src\main\AndroidManifest.xml" `
    -R "$build\res\compiled.zip" --auto-add-overlay --java "$build\gen" 2>&1 |
    Tee-Object "$build\aapt2-link.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'aapt2 link'

Write-Host '== pack dex + META-INF/xposed =='
& $py "$proj\tools\pack_apk.py" "$build\base.apk" "$build\dex\classes.dex" `
    "$proj\src\main\resources" "$build\packed-unaligned.apk" 2>&1 |
    Tee-Object "$build\pack.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'pack'

Write-Host '== zipalign =='
& "$bt\zipalign.exe" -f -p 4 "$build\packed-unaligned.apk" "$build\packed-aligned.apk" 2>&1 |
    Tee-Object "$build\zipalign.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'zipalign'

Write-Host '== apksigner =='
if (-not (Test-Path $keystore)) { throw "keystore missing: $keystore" }
$outApk = "$dist\vivo-motor-lsp-v1.6.0.apk"
& "$bt\apksigner.bat" sign --ks $keystore --ks-pass pass:android --key-pass pass:android `
    --out $outApk "$build\packed-aligned.apk" 2>&1 |
    Tee-Object "$build\apksigner.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'apksigner sign'
& "$bt\apksigner.bat" verify --verbose --print-certs $outApk 2>&1 |
    Tee-Object "$build\verify.log" | ForEach-Object { Write-Host $_ }
Assert-Ok 'apksigner verify'

& "$bt\aapt2.exe" dump badging $outApk 2>$null | Select-Object -First 4 | ForEach-Object { Write-Host $_ }
$hash = (Get-FileHash $outApk -Algorithm SHA256).Hash
Write-Host "APK: $outApk"
Write-Host "SHA256: $hash"
Write-Host "SIZE: $((Get-Item $outApk).Length)"
