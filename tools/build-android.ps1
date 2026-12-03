param([string]$DevRoot = 'D:\Dev\Env')

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$go = Join-Path $DevRoot 'go1.27.3\go\bin\go.exe'
$ndk = Join-Path $DevRoot 'android-ndk-r28c\toolchains\llvm\prebuilt\windows-x86_64\bin'
$gradle = Join-Path $DevRoot 'gradle-8.14.3\bin\gradle.bat'
$env:JAVA_HOME = Join-Path $DevRoot 'jdk-17.0.17'
$env:ANDROID_HOME = Join-Path $DevRoot 'android-sdk'
$env:GRADLE_USER_HOME = Join-Path $DevRoot 'gradle-user-home'
$env:GOCACHE = Join-Path $DevRoot 'go1.27.3\build-cache'
$env:GOMODCACHE = Join-Path $DevRoot 'go1.27.3\mod-cache'
$env:GOTOOLCHAIN = 'local'

$preflight = Join-Path (Split-Path -Parent $DevRoot) 'Scripts\Ensure-DevEnv.ps1'
if (Test-Path -LiteralPath $preflight) {
    & $preflight @('go-1.27.3', 'android-ndk-r28c', 'gradle-8.14.3', 'android-platform-36', 'android-build-tools-35.0.0')
}

Push-Location (Join-Path $project 'backend')
try {
    & $go test ./...
    if ($LASTEXITCODE -ne 0) { throw 'Go tests failed.' }

    $env:GOOS = 'android'
    $env:CGO_ENABLED = '1'
    $targets = @(
        @{Abi = 'armeabi-v7a'; Arch = 'arm'; Triple = 'armv7a-linux-androideabi24'},
        @{Abi = 'x86'; Arch = '386'; Triple = 'i686-linux-android24'},
        @{Abi = 'arm64-v8a'; Arch = 'arm64'; Triple = 'aarch64-linux-android24'},
        @{Abi = 'x86_64'; Arch = 'amd64'; Triple = 'x86_64-linux-android24'}
    )
    foreach ($target in $targets) {
        $env:GOARCH = $target.Arch
        $env:CC = (Join-Path $ndk 'clang.exe') + ' --target=' + $target.Triple
        $dir = Join-Path $project ('app\build\tvbridge\' + $target.Abi)
        New-Item -ItemType Directory -Path $dir -Force | Out-Null
        & $go build -trimpath -buildmode=pie -ldflags '-s -w' -o (Join-Path $dir 'libtvbridge.so') ./cmd/tvbridge
        if ($LASTEXITCODE -ne 0) { throw "Could not build the bridge for $($target.Abi)." }
    }
} finally {
    Pop-Location
}

Push-Location $project
try {
    & $gradle --console=plain :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
    if ($LASTEXITCODE -ne 0) { throw 'Android build or checks failed.' }
} finally {
    Pop-Location
}
