<#
Range l'application construite dans un paquet MSIX, pour le Microsoft Store. Il n'est pas signé : le Store le signe.

Usage, sous Windows (PowerShell 7, SDK Windows) :
  ./gradlew :composeApp:createReleaseDistributable
  pwsh scripts/paquet_msix.ps1
Résultat : composeApp/build/msix/VetNutriMP-<version>-x64.msix
#>
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
Set-Location (Join-Path $PSScriptRoot '..')

$application = 'composeApp/build/compose/binaries/main-release/app/VetNutriMP'
if (-not (Test-Path "$application/VetNutriMP.exe")) {
    throw 'Application absente : lancer ./gradlew :composeApp:createReleaseDistributable'
}
$lue = [regex]::Match((Get-Content -Raw composeApp/build.gradle.kts), 'val versionApp = "(\d+\.\d+\.\d+)"')
if (-not $lue.Success) { throw 'versionApp introuvable dans composeApp/build.gradle.kts' }
$version = $lue.Groups[1].Value + '.0' # le quatrième nombre est réservé au Store

$sdk = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\10.*\x64\makeappx.exe" |
    Sort-Object { [version] $_.Directory.Parent.Name } | Select-Object -Last 1
if (-not $sdk) { throw 'SDK Windows introuvable' }
$sdk = $sdk.DirectoryName

$dossier = Join-Path $PWD 'composeApp/build/msix'
if (Test-Path $dossier) { Remove-Item -Recurse -Force $dossier }
$contenu = "$dossier/contenu"
$ressources = "$dossier/ressources"
New-Item -ItemType Directory -Force "$ressources/images" | Out-Null
Copy-Item -Recurse $application $contenu # garde la date des fichiers, que l'archive de classes de Java compare

# Images : l'icône de l'application, aux tailles de Windows. « unplated » : sans cadre, pour la barre des tâches.
Add-Type -AssemblyName System.Drawing
$icone = [System.Drawing.Image]::FromFile("$PWD/composeApp/src/desktopMain/resources/icon.png")
function Reduire([int] $taille, [string] $nom) {
    $image = [System.Drawing.Bitmap]::new($taille, $taille)
    $dessin = [System.Drawing.Graphics]::FromImage($image)
    $dessin.InterpolationMode = 'HighQualityBicubic'
    $dessin.PixelOffsetMode = 'HighQuality'
    $dessin.DrawImage($icone, 0, 0, $taille, $taille)
    $image.Save("$ressources/images/$nom.png", [System.Drawing.Imaging.ImageFormat]::Png)
    $dessin.Dispose()
    $image.Dispose()
}
Reduire 50 'StoreLogo'
Reduire 150 'Square150x150Logo'
Reduire 300 'Square150x150Logo.scale-200'
Reduire 44 'Square44x44Logo'
foreach ($taille in 16, 24, 32, 48, 256) {
    Reduire $taille "Square44x44Logo.targetsize-$taille"
    Reduire $taille "Square44x44Logo.targetsize-${taille}_altform-unplated"
}
$icone.Dispose()

$manifeste = [xml] (Get-Content -Raw composeApp/msix/AppxManifest.xml)
$manifeste.Package.Identity.Version = $version
$manifeste.Save("$contenu/AppxManifest.xml")

# Index des images : sans lui, Windows ne connaît que les tailles nommées dans le manifeste
$reglages = "$dossier/priconfig.xml"
& "$sdk/makepri.exe" createconfig /cf $reglages /dq fr-FR /pv 10.0.0 /o | Out-Null
$xml = [xml] (Get-Content -Raw $reglages)
$decoupe = $xml.SelectSingleNode('/resources/packaging')
if ($decoupe) { $decoupe.ParentNode.RemoveChild($decoupe) | Out-Null } # un seul index, pas un par langue
$xml.Save($reglages)
& "$sdk/makepri.exe" new /pr $ressources /cf $reglages /in $manifeste.Package.Identity.Name /of "$contenu/resources.pri" /o
Copy-Item -Recurse "$ressources/images" $contenu

$paquet = "$dossier/VetNutriMP-$version-x64.msix"
& "$sdk/makeappx.exe" pack /d $contenu /p $paquet /o | Select-Object -Last 2
Write-Output "$paquet : $([math]::Round((Get-Item $paquet).Length / 1MB)) Mo"
