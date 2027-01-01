<#
Contrôle le paquet MSIX : l'installe comme le ferait le Store, l'ouvre et vérifie qu'il reste ouvert.
À lancer sur une machine jetable (CI) : ajoute un certificat d'essai à la machine et y installe l'application.
Usage : pwsh scripts/check_msix.ps1
#>
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
Set-Location (Join-Path $PSScriptRoot '..')
Import-Module Appx -UseWindowsPowerShell -WarningAction SilentlyContinue

$duree = 40 # secondes pendant lesquelles l'application doit rester ouverte
$paquet = Get-Item composeApp/build/msix/*.msix
$manifeste = [xml] (Get-Content -Raw composeApp/build/msix/contenu/AppxManifest.xml)
$editeur = $manifeste.Package.Identity.Publisher
$travail = New-Item -ItemType Directory -Force (Join-Path $env:RUNNER_TEMP 'msix')
$classes = "$env:PUBLIC\vetnutri-classes.txt"

# Windows n'installe que des paquets signés : une copie l'est, par un certificat d'essai. Le paquet du Store reste intact.
$certificat = New-SelfSignedCertificate -Type Custom -Subject $editeur -KeyUsage DigitalSignature `
    -CertStoreLocation Cert:\CurrentUser\My -TextExtension '2.5.29.37={text}1.3.6.1.5.5.7.3.3', '2.5.29.19={text}'
Export-Certificate -Cert $certificat -FilePath "$travail/essai.cer" | Out-Null
Import-Certificate -FilePath "$travail/essai.cer" -CertStoreLocation Cert:\LocalMachine\TrustedPeople | Out-Null
$signe = "$travail/essai.msix"
Copy-Item $paquet $signe
$signtool = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\10.*\x64\signtool.exe" | Select-Object -Last 1
& $signtool sign /q /fd SHA256 /sha1 $certificat.Thumbprint $signe
Add-AppxPackage $signe
$installe = Get-AppxPackage $manifeste.Package.Identity.Name
Write-Output "Installé : $($installe.PackageFullName)"

# Java note d'où vient chaque classe : « (top) » pour celles de l'archive faite à l'empaquetage (démarrage rapide).
# Une application du Store reçoit les variables de la machine, pas celles de ce script.
[Environment]::SetEnvironmentVariable('JAVA_TOOL_OPTIONS', "-Xlog:class+load:file=$classes", 'Machine')
try {
    Start-Process "shell:AppsFolder\$($installe.PackageFamilyName)!VetNutriMP"
    Start-Sleep $duree
} finally {
    [Environment]::SetEnvironmentVariable('JAVA_TOOL_OPTIONS', $null, 'Machine')
}

$ouverts = Get-Process VetNutriMP -ErrorAction SilentlyContinue | Where-Object { $_.Path -like '*\WindowsApps\*' }
if (-not $ouverts) { throw "L'application s'est arrêtée au démarrage" }
$fenetre = $ouverts | Where-Object MainWindowTitle | Select-Object -First 1
Write-Output "Ouverte après $duree s, fenêtre : « $($fenetre.MainWindowTitle) »"
if (-not $fenetre) { throw "L'application n'a pas de fenêtre" }

$journal = [System.IO.FileStream]::new($classes, 'Open', 'Read', 'ReadWrite')
$archivees = ([regex]::Matches([System.IO.StreamReader]::new($journal).ReadToEnd(), 'shared objects file \(top\)')).Count
Write-Output "Classes prises dans l'archive : $archivees"
if ($archivees -le 1000) { throw 'Archive de classes absente ou refusée' }
$ouverts | Stop-Process -Force
Remove-AppxPackage $installe.PackageFullName
