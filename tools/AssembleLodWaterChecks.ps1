param([string]$ReportDirectory='build/reports/lod-water-2026-10-30',[string]$FinalRun='water-ready')
$ErrorActionPreference='Stop'
$taskRoot=Split-Path $PSScriptRoot -Parent
$taskReport=Join-Path $taskRoot $ReportDirectory
$matched=@('coast','coast-turn','ocean','waterline','underwater','underwater-up','seam-crossed','high-coast')
$extra=@('ocean-settled','ocean-native','seabed-native','seabed-lod','seabed-turn','seabed-up')
foreach($run in @('before',$FinalRun)) {
    $poses=Get-Content (Join-Path $taskReport "$run/water.txt") -Raw
    if($poses -match '\bFAIL\b' -or !$poses.Contains('PASS captures')){throw "Incomplete captures: $run"}
    foreach($name in $matched) {
        if(!$poses.Contains("$name pos=") -or !(Test-Path (Join-Path $taskReport "$run/screenshots/$name.png"))){throw "Missing $run/$name"}
    }
}
foreach($name in $extra){if(!(Test-Path (Join-Path $taskReport "$FinalRun/screenshots/$name.png"))){throw "Missing $FinalRun/$name"}}
$baselinePoses=Get-Content (Join-Path $taskReport 'before/water.txt') -Raw
$finalPoses=Get-Content (Join-Path $taskReport "$FinalRun/water.txt") -Raw
foreach($name in $matched) {
    $pattern='(?m)^'+[regex]::Escape($name)+' pos=\(([-\d.]+), ([-\d.]+), ([-\d.]+)\).*fluid=(\w+)'
    $a=[regex]::Match($baselinePoses,$pattern);$b=[regex]::Match($finalPoses,$pattern)
    if(!$a.Success -or !$b.Success){throw "Missing camera record: $name"}
    $xDelta=[double]$a.Groups[1].Value-[double]$b.Groups[1].Value
    if([Math]::Abs($xDelta-32768*[Math]::Round($xDelta/32768)) -gt 0.001 -or
       $a.Groups[2].Value -ne $b.Groups[2].Value -or $a.Groups[3].Value -ne $b.Groups[3].Value -or
       $a.Groups[4].Value -ne $b.Groups[4].Value){throw "Mismatched canonical pose/fluid: $name"}
}
$tests=0;$failures=0;$errors=0
foreach($file in Get-ChildItem (Join-Path $taskRoot 'build/test-results/test') -Filter TEST-*.xml) {
    [xml]$xml=Get-Content $file.FullName
    $tests += [int]$xml.testsuite.tests;$failures += [int]$xml.testsuite.failures;$errors += [int]$xml.testsuite.errors
}
if($tests -lt 102 -or $failures -ne 0 -or $errors -ne 0){throw "Failed unit tests: $tests/$failures/$errors"}
$memory=@(foreach($file in Get-ChildItem $taskReport -Filter '*.memory.json'){
    $run=Get-Content $file.FullName -Raw | ConvertFrom-Json
    $run | Add-Member -NotePropertyName artifact -NotePropertyValue $file.Name -PassThru
})
foreach($name in @('before',$FinalRun,'normal-build')) {
    $run=$memory | Where-Object {$_.artifact -eq "$name.memory.json"}
    if(!$run -or $run.exitCode -ne 0 -or $run.memoryStopped){throw "Required run failed: $name"}
}
$jar=Get-Item (Join-Path $taskRoot 'build/libs/serilis-26.3-0.6.0-beta.jar')
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead($jar.FullName)
try {
    if(@($zip.Entries | Where-Object {$_.FullName -match '(Smoke|FixtureWorldWarnings).*\.class$'}).Count){throw 'Fixture hooks in normal jar'}
    foreach($part in @('lod/LevelRendererLodPassMixin.class','lod/LodSectionMask.class')) {
        if(!@($zip.Entries | Where-Object {$_.FullName.EndsWith($part)}).Count){throw "Missing $part"}
    }
} finally {$zip.Dispose()}
$metrics=[ordered]@{
    unitTests=$tests;failures=$failures;errors=$errors;matchedViews=$matched;additionalViews=$extra;finalRun=$FinalRun
    fixtureOverrides=[ordered]@{depthHandover=$true;seafloor=$true;texturedWater=$false;waterAbsorption=$false;waterOpacity=1;ditherTransitions=$false}
    peakPrivateMiB=($memory | Measure-Object peakPrivateMiB -Maximum).Maximum
    peakWorkingSetMiB=($memory | Measure-Object peakWorkingSetMiB -Maximum).Maximum
    stopThresholdMiB=3840;pollingMilliseconds=500;guardStoppedRuns=@($memory | Where-Object memoryStopped)
    jar=$jar.FullName;jarSha256=(Get-FileHash $jar.FullName).Hash;toolHooksPackaged=$false
    notes=@('Canonical camera positions match; X aliases differ by 32768 blocks.',
        'Early captures include active refinement; settled ocean is a separate check.',
        'Deep underwater views hide the bed in fog; additional views are near the actual bed.',
        'Surface absorption does not prove topological agreement between coarse and fine meshes.')
    pending=@('Thin bright bed seams in coast-turn; topology-aware stitching','Improved transparency runtime qualification',
        'Other GPUs/backends and shader packs','Multiplayer and cube-option combinations','Long travel and maximum distances',
        'Full submerged caves','Extra absorption with an optical model shared by native water')
    memory=$memory
}
$metrics | ConvertTo-Json -Depth 10 | Set-Content (Join-Path $taskReport 'metrics.json')
$gallery=''
foreach($name in $matched) {
    $gallery+="<section><h2>$name</h2><div class='pair'>"
    foreach($run in @('before',$FinalRun)) {
        $url="$run/screenshots/$name.png"
        $gallery+="<figure><a href='$url'><img src='$url' loading='lazy'></a><figcaption>$run</figcaption></figure>"
    }
    $gallery+='</div></section>'
}
$gallery+='<h2>Additional submerged and settled views</h2><div class="pair">'
foreach($name in $extra){$url="$FinalRun/screenshots/$name.png";$gallery+="<figure><a href='$url'><img src='$url' loading='lazy'></a><figcaption>$name</figcaption></figure>"}
$gallery+='</div>'
$gallery+='<h2>Underwater defect isolated during this work</h2><p>The intermediate revision still drew a bright coarse plate over native seabed. This is a comparison from the same underwater pose, not a claim that the original baseline contained these extra captures.</p><div class="pair">'
foreach($entry in @(@('refined','seabed-native','Native bed reference'),@('refined','seabed-lod','Intermediate: incorrect bright LoD plate'),@($FinalRun,'seabed-lod','Final submerged handover'))) {
    $url="$($entry[0])/screenshots/$($entry[1]).png"
    $gallery+="<figure><a href='$url'><img src='$url' loading='lazy'></a><figcaption>$($entry[2])</figcaption></figure>"
}
$gallery+='</div>'
$records='<ul>'
foreach($run in $memory){$records+="<li><a href='$($run.artifact)'>$($run.label)</a>: private $($run.peakPrivateMiB) MiB, resident $($run.peakWorkingSetMiB) MiB; guard stopped: $($run.memoryStopped)</li>"}
$records+='</ul>'
@"
<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Terrain coverage and water — 2026-10-30</title>
<style>body{background:#111923;color:#e2eaf4;font:16px/1.5 system-ui;margin:32px auto;padding:0 24px;max-width:1500px}h1,h2{line-height:1.2}a{color:#9ecafa}.pair{display:grid;grid-template-columns:repeat(auto-fit,minmax(340px,1fr));gap:16px}figure{margin:0;background:#1d2a38;padding:10px}img{display:block;width:100%;height:auto}figcaption{padding-top:8px}section{margin:32px 0}code{background:#253345;padding:2px 5px}</style>
<h1>Terrain coverage and water</h1><p>Matched seed-777 deeper-world views on OpenGL. Cube options off. Default distant water stays untextured.</p>
<p>Depth-aware fallback, opaque/water pass ordering, bed ownership and retained seabed are implemented. Compare the underwater bed as well as the surface. The baseline and final camera X coordinates can differ by one 32,768-block wrapping period.</p>
<p>$tests unit tests passed. Normal packaging passed without fixture hooks. <a href='metrics.json'>Structured results and jar SHA-256</a>.</p>
<p>The fixture applies runtime overrides listed in the structured results. The saved on-disk client config can contain different values; it is not a runtime readback.</p>
<p>The reproduced coastal and wrapping water patches are filled. Broad water bands, triangular fog and the bright plate over native seabed are corrected in these views. Thin bright bed seams remain in coast-turn. These captures use classic transparency; improved transparency, other backends, shader packs and long travel need separate qualification. Initial coarse terrain can still refine visibly. Extra absorption is experimental and off.</p>
$gallery
<h2>RAM records</h2><p>Process-tree samples every 500 ms, stop threshold 3,840 MiB. Peak private memory: $($metrics.peakPrivateMiB) MiB. Resident peak: $($metrics.peakWorkingSetMiB) MiB. This is not an instantaneous allocation guarantee.</p>$records
<p><a href='../../../docs/lod-water-checks.md'>Implementation, controls and research references</a></p>
</html>
"@ | Set-Content (Join-Path $taskReport 'index.html')
[pscustomobject]$metrics | Select-Object unitTests,failures,errors,peakPrivateMiB,peakWorkingSetMiB,jarSha256 | ConvertTo-Json
