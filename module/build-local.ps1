<#
.SYNOPSIS
  Builds the Ignition Helper module without Gradle: compiles against the Designer jars that the
  Designer Launcher already cached, runs the self-tests and zips an unsigned .modl.
.PARAMETER Test
  Only compile and run the self-tests (no Ignition jars needed).
.PARAMETER Jdk
  JDK 17+ folder (the one containing bin\javac.exe). Default: JAVA_HOME, then javac on PATH,
  then the usual install folders.
.PARAMETER Lib
  Folder with the Designer's jars. Default: %USERPROFILE%\.ignition\cache\resources\platform.
.PARAMETER IgnitionVersion
  Which cached Designer version to compile against (default: the newest designer-*.jar).
#>
param(
    [switch]$Test,
    [string]$Jdk,
    [string]$Lib = "$env:USERPROFILE\.ignition\cache\resources\platform",
    [string]$IgnitionVersion
)
$ErrorActionPreference = 'Stop'
$Version = '1.0.23'
$ModuleId = 'community.master-ignition-helper'
$ModuleName = 'Master Ignition Helper'
$FileBase = 'master-ignition-helper'
$Here = $PSScriptRoot
$Src = Join-Path $Here 'designer\src\main\java'
$TestSrc = Join-Path $Here 'designer\src\test\java'
$Out = Join-Path $Here 'build-local'
$Sample = Join-Path $Here '..\tests\indent-sample.py'

function Find-JdkBin {
    $candidates = @()
    if ($Jdk) { $candidates += $Jdk }
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $onPath = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($onPath) { $candidates += (Split-Path (Split-Path $onPath.Source)) }
    foreach ($root in 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Microsoft',
                      'C:\Program Files\Zulu', 'C:\Program Files\Java', 'C:\Program Files\Amazon Corretto') {
        if (Test-Path $root) {
            $candidates += Get-ChildItem $root -Directory | Where-Object { $_.Name -match 'jdk' } |
                Sort-Object Name -Descending | ForEach-Object FullName
        }
    }
    foreach ($c in $candidates) {
        $bin = Join-Path $c 'bin'
        if (Test-Path (Join-Path $bin 'javac.exe')) { return $bin }
    }
    throw "No JDK found (need javac.exe, JDK 17 or newer). Install one, or pass -Jdk <folder>."
}

# The Designer Launcher keeps each jar as <name>.jar\<hash>\<name>.jar. For every artifact keep
# the newest version (designer-8.3.11 over 8.3.7), and for unversioned names (common.jar) the
# newest copy on disk.
function Get-DesignerJars {
    if (-not (Test-Path $Lib)) { throw "Designer jar cache not found: $Lib (open a Designer once, or pass -Lib)." }
    $all = Get-ChildItem $Lib -Recurse -Filter *.jar -File
    $best = @{}
    foreach ($j in $all) {
        $name = [IO.Path]::GetFileNameWithoutExtension($j.Name)
        $m = [regex]::Match($name, '^(.*?)-(\d+(\.\d+)*)(-.*)?$')
        $art = $name; $ver = [version]'0.0'
        if ($m.Success) {
            $v = $m.Groups[2].Value
            if ($v -notmatch '\.') { $v += '.0' }
            try { $ver = [version]$v; $art = $m.Groups[1].Value } catch { }
        }
        $key = $art
        $cur = $best[$key]
        $better = (-not $cur) -or ($ver -gt $cur.Ver) -or ($ver -eq $cur.Ver -and $j.LastWriteTime -gt $cur.File.LastWriteTime)
        if ($better) { $best[$key] = [pscustomobject]@{ File = $j; Ver = $ver } }
    }
    if ($IgnitionVersion) {
        $d = $all | Where-Object { $_.Name -eq "designer-$IgnitionVersion.jar" } | Select-Object -First 1
        if (-not $d) { throw "designer-$IgnitionVersion.jar not in $Lib" }
        $best['designer'] = [pscustomobject]@{ File = $d; Ver = [version]$IgnitionVersion }
    }
    if (-not $best['designer']) { throw "No designer-*.jar in $Lib" }
    Write-Host ("Compiling against designer-{0}.jar" -f $best['designer'].Ver)
    return $best.Values | ForEach-Object { $_.File.FullName }
}

$bin = Find-JdkBin
$javac = Join-Path $bin 'javac.exe'; $java = Join-Path $bin 'java.exe'; $jar = Join-Path $bin 'jar.exe'
Write-Host "JDK: $bin"

# Only the compiled classes are cleared here: a -Test run must not delete modules already built.
$classes = Join-Path $Out 'classes'; $testClasses = Join-Path $Out 'test-classes'
foreach ($d in $testClasses, $(if (-not $Test) { $classes })) {
    if ($d -and (Test-Path $d)) { Remove-Item $d -Recurse -Force }
}
New-Item -ItemType Directory -Force $classes, $testClasses | Out-Null

# --- self-tests: the pure classes only, no Ignition jars --------------------------------------
$pure = 'IndentGuard', 'Functions', 'Fuzzy', 'Definitions', 'LineCopy', 'MultiCursor', 'Shortcuts', 'GuideText', 'Snippets' | ForEach-Object { Join-Path $Src "community\ignitionhelper\$_.java" }
& $javac --release 17 -encoding UTF-8 -d $testClasses @pure (Join-Path $TestSrc 'community\ignitionhelper\SelfTest.java')
if ($LASTEXITCODE) { throw "javac (self-test) failed" }
$guidePage = Join-Path $Here 'designer\src\main\resources\community\ignitionhelper\guide\guide.html'
$testArgs = @("-Dguide=$guidePage", '-cp', $testClasses, 'community.ignitionhelper.SelfTest')
if (Test-Path $Sample) { $testArgs += (Resolve-Path $Sample).Path }
& $java @testArgs
if ($LASTEXITCODE) { throw "Self-tests failed" }
if ($Test) { return }

# --- the module ----------------------------------------------------------------------------------
$cp = (Get-DesignerJars) -join ';'
$sources = Get-ChildItem $Src -Recurse -Filter *.java | ForEach-Object FullName
$argFile = Join-Path $Out 'javac.args'
# an @argfile keeps the long classpath off the command line; quote paths, forward slashes
$lines = @('--release', '17', '-encoding', 'UTF-8', '-Xlint:deprecation', '-d', ('"' + ($classes -replace '\\', '/') + '"'),
           '-cp', ('"' + ($cp -replace '\\', '/') + '"')) + ($sources | ForEach-Object { '"' + ($_ -replace '\\', '/') + '"' })
[IO.File]::WriteAllLines($argFile, $lines)
& $javac "@$argFile"
if ($LASTEXITCODE) { throw "javac failed" }

$stage = Join-Path $Out 'modl'
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
Get-ChildItem $Out -Filter *.modl | Remove-Item -Force   # the previous build's modules
New-Item -ItemType Directory -Force $stage | Out-Null
# license.html: the gateway shows it on install, as the "license agreement" step after the
# certificate (rendered as sanitized HTML): one line on what it is, then the MIT license (since 1.0.22).
Copy-Item (Join-Path $Here 'license.html') (Join-Path $stage 'license.html')
# license.html is FROZEN (changed once, in 1.0.22, before anyone else had it): the gateway (8.3.11) can't upgrade to a version whose license.html
# differs byte for byte from the installed one's (README, "The license page"). Changing it means
# every gateway has to uninstall and reinstall once; if that's really wanted, update this hash.
$LicenseSha256 = '10A9D979DB9035CC450D8E8AFF3E1F99F071ACCB80C4B3B61DA17523FAACBE42'
if ((Get-FileHash (Join-Path $Here 'license.html') -Algorithm SHA256).Hash -ne $LicenseSha256) {
    Write-Warning "license.html changed: gateways that have an earlier version can't upgrade to this one (Accept License fails with 'Module EULA already accepted'); they must uninstall it, then install this one. Revert license.html, or update `$LicenseSha256 in build-local.ps1 if the change is meant."
}
# Resources (the guide page and its pictures) go into the jar next to the classes; the guide
# folder's README.md is for whoever edits the guide, not for the module.
$Res = Join-Path $Here 'designer\src\main\resources'
if (Test-Path $Res) {
    Get-ChildItem $Res -Recurse -File | Where-Object { $_.Extension -ne '.md' } | ForEach-Object {
        $to = Join-Path $classes $_.FullName.Substring($Res.Length + 1)
        New-Item -ItemType Directory -Force (Split-Path $to) | Out-Null
        Copy-Item $_.FullName $to
    }
}
$jarName = "$FileBase-designer-$Version.jar"
& $jar --create --file (Join-Path $stage $jarName) -C $classes .
if ($LASTEXITCODE) { throw "jar failed" }

$moduleXml = @"
<?xml version="1.0" encoding="UTF-8"?>
<modules>
	<module>
		<name>$ModuleName</name>
		<id>$ModuleId</id>
		<version>$Version</version>
		<description>Keyboard shortcuts for the Designer: switch editor tabs, quick-open any resource by name, go to function, and a tabs/spaces check before saving.</description>
		<requiredIgnitionVersion>8.3.0</requiredIgnitionVersion>
		<requiredFrameworkVersion>8</requiredFrameworkVersion>
		<freeModule>true</freeModule>
		<license>license.html</license>
		<hook scope="D">community.ignitionhelper.DesignerHook</hook>
		<jar scope="D">$jarName</jar>
	</module>
</modules>
"@
[IO.File]::WriteAllText((Join-Path $stage 'module.xml'), $moduleXml, (New-Object Text.UTF8Encoding $false))

$modl = Join-Path $Out "$FileBase-$Version-unsigned.modl"
& $jar --create --no-manifest --file $modl -C $stage .
if ($LASTEXITCODE) { throw "zipping the .modl failed" }
Write-Host "Built $modl"

# --- signing (self-signed certificate in signing\, see README "Signing") ---------------------
$signDir = Join-Path $Here 'signing'
$signProps = Join-Path $signDir 'signing.properties'
if (Test-Path $signProps) {
    $p = @{}
    foreach ($l in Get-Content $signProps) { if ($l -match '^\s*([^#=]+?)\s*=\s*(.*)$') { $p[$Matches[1]] = $Matches[2] } }
    $signed = Join-Path $Out "$FileBase-$Version.modl"
    & $java (Join-Path $Here 'tools\SignModl.java') $modl $signed (Join-Path $signDir $p.keystore) $p.alias $p.password (Join-Path $signDir 'chain.p7b')
    if ($LASTEXITCODE) { throw "signing failed" }
    Write-Host "Signed $signed"
} else {
    Write-Host "No signing\signing.properties: only the unsigned module was built."
}
