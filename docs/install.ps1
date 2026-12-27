# Installs the latest Bazar TV release on an LG TV with Developer Mode and Key Server on.
# Windows 10/11, in PowerShell:  irm https://josekill09.github.io/bazar-tv-webos/install.ps1 | iex
# Nothing is left on this computer: the TV key and the download are deleted when it ends.
& {
  $ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'
  [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor 3072
  $repo = if ($env:BAZAR_REPO) { $env:BAZAR_REPO } else { 'https://raw.githubusercontent.com/JoseKill09/bazar-tv-webos/main/docs/r.json' }
  $es = (Get-Culture).TwoLetterISOLanguageName -eq 'es'
  function T($en, $sp) { if ($es) { $sp } else { $en } }
  $dir = Join-Path ([IO.Path]::GetTempPath()) ('bazar-' + [guid]::NewGuid().ToString('N')); $key = Join-Path $dir 'key'; $ipk = Join-Path $dir 'bazar.ipk'
  # Random names on the TV, so that another app cannot guess them and swap the file between the check and the install
  $rid = [guid]::NewGuid().ToString('N').Substring(0, 16); $rIpk = "/media/developer/temp/bazar-$rid.ipk"; $rLog = "/media/developer/temp/bazar-$rid.log"; $sent = $false; $ssh = $null
  function Get-Key($ip) { try { $c = New-Object Net.WebClient; $t = $c.DownloadString("http://${ip}:9991/webos_rsa"); if ($t -match 'PRIVATE KEY') { $t } } catch { } }
  function Run($exe, $arguments, $in) { # raw bytes on standard input: PowerShell pipes and redirections alter binary files
    $s = New-Object Diagnostics.ProcessStartInfo; $s.FileName = (Get-Command $exe -CommandType Application | Select-Object -First 1).Source; $s.Arguments = $arguments
    $s.UseShellExecute = $false; $s.RedirectStandardInput = $true; $s.RedirectStandardOutput = $true; $s.RedirectStandardError = $true
    $p = [Diagnostics.Process]::Start($s); $o = $p.StandardOutput.ReadToEndAsync(); $e = $p.StandardError.ReadToEndAsync(); $w = $null
    if ($in) { $b = [IO.File]::ReadAllBytes($in); try { $p.StandardInput.BaseStream.Write($b, 0, $b.Length); $p.StandardInput.BaseStream.Flush() } catch { $w = 1 } }
    try { $p.StandardInput.BaseStream.Close() } catch { }
    $p.WaitForExit(); @{ Code = $(if ($w) { 1 } else { $p.ExitCode }); Out = $o.Result; Err = $e.Result }
  }
  $enc = [Console]::InputEncoding; try { [Console]::InputEncoding = New-Object Text.UTF8Encoding $false } catch { } # no byte order mark
  try {
    foreach ($c in 'ssh', 'ssh-keygen') { if (-not (Get-Command $c -ErrorAction SilentlyContinue)) { throw (T "Missing: $c. In Windows Settings > Optional features, add OpenSSH Client." "Falta $c. En Configuración de Windows > Características opcionales, añade Cliente OpenSSH.") } }
    New-Item -ItemType Directory $dir | Out-Null
    Write-Host (T 'Bazar TV installer. On the TV, open the Developer Mode app and leave it open with Key Server on.' 'Instalador de Bazar TV. En la tele, abre la app Developer Mode y déjala abierta con Key Server encendido.')

    # 1. The TV: with Key Server on, it offers its (encrypted) key on port 9991
    $ip = $env:TV_IP
    if (-not $ip) {
      $me = $null; try { $u = New-Object Net.Sockets.UdpClient; $u.Connect('1.1.1.1', 53); $me = $u.Client.LocalEndPoint.Address.ToString(); $u.Close() } catch { }
      if ($me -match '^(10|172|192\.168)\.') {
        Write-Host (T 'Looking for the TV on your network...' 'Buscando la tele en tu red...')
        $net = $me -replace '\.\d+$', ''; $tries = foreach ($i in 1..254) { $s = New-Object Net.Sockets.TcpClient; @{ Ip = "$net.$i"; S = $s; R = $s.ConnectAsync("$net.$i", 9991) } }
        Start-Sleep -Seconds 3
        $found = @($tries | Where-Object { $_.S.Connected } | ForEach-Object { $_.Ip }); foreach ($t in $tries) { $t.S.Dispose() }
        $found = @($found | Where-Object { Get-Key $_ }); if ($found.Count -eq 1) { $ip = $found[0]; Write-Host (T "TV found: $ip" "Tele encontrada: $ip") }
      }
    }
    while ($true) {
      if (-not $ip) { $ip = (Read-Host (T 'TV IP address' 'Dirección IP de la tele')).Trim() }
      $k = if ($ip -match '^\d+\.\d+\.\d+\.\d+$') { Get-Key $ip }; if ($k) { break }
      $m = T "No answer from $ip. Check that Key Server is on and that both are on the same network." "$ip no responde. Comprueba que Key Server esté encendido y que ambos estén en la misma red."
      if ($env:TV_IP) { throw $m }; Write-Host $m; $ip = $null
    }
    [IO.File]::WriteAllText($key, ($k -replace "`r", '').TrimEnd() + "`n")
    if ($env:OS -eq 'Windows_NT') { icacls $key /inheritance:r /grant:r "$([Security.Principal.WindowsIdentity]::GetCurrent().Name):F" | Out-Null } else { chmod 600 $key }

    # 2. The 6-character passphrase opens that key
    for ($n = 1; ; $n++) {
      $p = if ($env:TV_PASSPHRASE) { $env:TV_PASSPHRASE } else { (Read-Host (T 'Passphrase shown on the TV' 'Clave (passphrase) que muestra la tele')).Trim() }
      if ($p -match '^[A-Za-z0-9]+$' -and (Run 'ssh-keygen' "-p -P $p -N `"`" -f `"$key`"").Code -eq 0) { break }
      $m = T 'Wrong passphrase. Upper and lower case matter.' 'Clave incorrecta. Distingue mayúsculas y minúsculas.'
      if ($env:TV_PASSPHRASE -or $n -ge 5) { throw $m }; Write-Host $m
    }

    # 3. The TV's webOS version, read before downloading or sending anything. The orders travel on standard input, away from Windows quoting rules
    $ssh = "-i `"$key`" -p 9922 -o LogLevel=ERROR -o IdentitiesOnly=yes -o BatchMode=yes -o ConnectTimeout=10 -o StrictHostKeyChecking=no -o UserKnownHostsFile=/dev/null -o HostKeyAlgorithms=+ssh-rsa -o PubkeyAcceptedKeyTypes=+ssh-rsa prisoner@$ip"
    $q = Join-Path $dir 'q.sh'
    [IO.File]::WriteAllText($q, @'
luna-send-pub -n 1 -w 8000 luna://com.webos.service.tv.systemproperty/getSystemInfo '{"keys":["sdkVersion"]}' </dev/null
'@.Replace("`r", '') + "`nexit`n")
    $sdk = ''; try { $r = Run 'ssh' "-T $ssh sh" $q; if ($r.Out -match '"sdkVersion": *"([^"]*)"') { $sdk = $Matches[1] } } catch { }
    # What comes from the TV is only used if it is a plain number such as 11.2.0
    $chan = ''
    $major = if ($sdk -match '^[0-9]{1,3}(\.[0-9]{1,3}){0,3}\z') { [int]($sdk.Split('.')[0]) } else { 0 }
    if ($major -eq 0) { Write-Host (T 'Could not read the webOS version of the TV. Continuing; Bazar TV needs webOS 22 or later.' 'No se pudo leer la versión de webOS de la tele. Se continúa; Bazar TV necesita webOS 22 o posterior.') }
    elseif ($major -le 3) { throw (T "This TV has webOS 3 or older (internal version $sdk). Bazar TV cannot be installed on it, so nothing was installed. The Android app in `"Phone only`" mode can install apps from your phone." "Esta tele tiene webOS 3 o anterior (versión interna $sdk). Bazar TV no se puede instalar en ella, así que no se ha instalado nada. La app de Android en modo «Solo el móvil» puede instalar apps desde el móvil.") }
    elseif ($major -eq 4) { $chan = 'webos4'; Write-Host (T "This TV has webOS 4 (internal version $sdk). For webOS 4 there is a beta version of Bazar TV, made by a user: it can have faults." "Esta tele tiene webOS 4 (versión interna $sdk). Para webOS 4 hay una versión beta de Bazar TV, hecha por un usuario: puede tener fallos.") }
    elseif ($major -le 6) { $chan = 'webos5'; Write-Host (T "This TV has webOS 5 or 6 (internal version $sdk)." "Esta tele tiene webOS 5 o 6 (versión interna $sdk).") }
    elseif ($major -le 10) {
      $w = @{ 7 = 22; 8 = 23; 9 = 24; 10 = 25 }[$major] # internal number (sdkVersion) -> webOS name; the only place to change if the correspondence is corrected
      Write-Host (T "This TV has webOS $w (internal version $sdk). Bazar TV is compatible with it, but it has not been tested yet on a real TV with that version." "Esta tele tiene webOS $w (versión interna $sdk). Bazar TV es compatible, pero aún no se ha probado en una tele de verdad con esa versión.")
    }

    # 4. Latest release, checked against its published SHA-256
    Write-Host (T 'Downloading Bazar TV...' 'Descargando Bazar TV...')
    if ($chan) { $repo = $repo -replace 'r\.json$', "r-$chan.json" } # each TV gets only its own Bazar TV
    try { $app = (Invoke-RestMethod -UseBasicParsing $repo).packages[0].manifest }
    catch { if ($_.Exception.Response -and [int]$_.Exception.Response.StatusCode -eq 404) { throw (T "There is no version of Bazar TV for this TV yet, so nothing was installed. The Android app in `"Phone only`" mode can install apps from your phone." "Todavía no hay una versión de Bazar TV para esta tele, así que no se ha instalado nada. La app de Android en modo «Solo el móvil» puede instalar apps desde el móvil.") } else { throw } }
    if (-not $env:BAZAR_REPO -and $app.ipkUrl -notmatch '^https://') { throw (T 'The download address is not https. Not installed.' 'La dirección de descarga no es https. No se ha instalado.') }
    Invoke-WebRequest -UseBasicParsing $app.ipkUrl -OutFile $ipk
    if (-not $app.ipkHash.sha256 -or (Get-FileHash $ipk -Algorithm SHA256).Hash -ne $app.ipkHash.sha256) { throw (T 'The downloaded file does not match its checksum. Not installed.' 'El archivo descargado no coincide con su huella. No se ha instalado.') }

    # 5. Send, install and open. The orders travel on standard input, away from Windows quoting rules
    Write-Host (T 'Installing on the TV...' 'Instalando en la tele...')
    $sent = $true
    $r = Run 'ssh' "-T $ssh `"cat > $rIpk; sha256sum $rIpk`"" $ipk
    if ($r.Code -ne 0 -or $r.Out.Trim() -notlike "$($app.ipkHash.sha256)*") { throw ((T 'The file did not reach the TV intact. Not installed. ' 'El archivo no llegó entero a la tele. No se ha instalado. ') + $r.Err) }
    $sh = Join-Path $dir 'go.sh'
    [IO.File]::WriteAllText($sh, @'
luna-send-pub -w 90000 -i luna://com.webos.appInstallService/dev/install '{"id":"tv.bazar.app","ipkUrl":"@IPK@","subscribe":true}' > @LOG@ 2>&1 </dev/null &
P=$!; n=0
while [ $n -lt 90 ] && ! grep -Eq '"state": *"installed"|FAILED|errorText|"returnValue": *false' @LOG@; do sleep 1; n=$((n+1)); done
kill $P 2>/dev/null; cat @LOG@
if grep -Eq '"state": *"installed"' @LOG@; then luna-send-pub -n 1 luna://com.webos.applicationManager/launch '{"id":"tv.bazar.app"}' </dev/null; fi
rm -f @LOG@ @IPK@
'@.Replace("`r", '').Replace('@IPK@', $rIpk).Replace('@LOG@', $rLog) + "`nexit`n")
    $r = Run 'ssh' "-T $ssh sh" $sh
    if ($r.Out -notmatch '"state": *"installed"') { throw ((T 'The TV did not confirm the installation. ' 'La tele no confirmó la instalación. ') + $r.Out + $r.Err) }
    Write-Host (T 'Done: Bazar TV is open on your TV. You can turn Key Server off now. Developer Mode expires after a while; Bazar TV has an option to renew the session (Settings > Your TV).' 'Listo: Bazar TV está abierta en tu tele. Ya puedes apagar Key Server. El modo desarrollador caduca al cabo de un tiempo; Bazar TV tiene una opción para renovar la sesión (Ajustes > Tu tele).')
  } catch { Write-Host $_.Exception.Message -ForegroundColor Red }
  finally { # whatever happens: remove what we left on the TV (if anything) and everything on this computer
    if ($sent -and $ssh -and (Test-Path $key)) { try { $null = Run 'ssh' "-T $ssh `"rm -f $rIpk $rLog`"" $null } catch { } }
    try { [Console]::InputEncoding = $enc } catch { }; if (Test-Path $dir) { Remove-Item $dir -Recurse -Force } }
}
