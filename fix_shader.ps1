
$content = Get-Content 'C:\Users\Norelys\Documents\mod astronomia\CieloReal-Fabric\src\main\java\com\norelys\cieloreal\client\SkyGL.java' -Raw
$content = $content -replace 'amb = 0\.020;', 'amb = 0.15; // Increased from 0.020 for daylight moon visibility'
Set-Content 'C:\Users\Norelys\Documents\mod astronomia\CieloReal-Fabric\src\main\java\com\norelys\cieloreal\client\SkyGL.java' $content -Encoding UTF8
Write-Host 'Shader amb fix applied'
