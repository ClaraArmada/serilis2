param([string]$ReportDirectory = 'build/reports/mountain-references-2026-10-25')
$ErrorActionPreference = 'Stop'
$workspace = (Resolve-Path "$PSScriptRoot/..").Path
$report = Join-Path $workspace $ReportDirectory
$catalog = @(Get-Content -LiteralPath (Join-Path $workspace 'docs/mountain-reference-catalog.json') -Raw | ConvertFrom-Json)
$sites = @(
    [ordered]@{id='alpine'; label='Cold coastal highlands — seed 42'; finding='The regional crop has terrace-like bands and broad wet corridors. Its local snow mask alone cannot establish a branching alpine massif. The widest frame clips the southern map edge.'},
    [ordered]@{id='belt'; label='Mountain/coast sample — default terrain seed'; finding='Strong local relief is present, but the narrow shoreline frame cannot qualify a continental mountain belt. Keep the larger-scale context visible.'},
    [ordered]@{id='margin'; label='Lower dissected margin — default terrain seed'; finding='Closely nested, repeated ridge/contour-like outlines dominate this sample. Compare their structural meaning and drainage against the Iran/Atlas references before treating every rounded form as an artifact.'},
    [ordered]@{id='interior'; label='Scouted interior highlands — seed 42'; finding='Selected with explicit dry-highland criteria, not selected to resemble a named real range. Nine dry probes do not guarantee an entirely dry crop.'}
)
$cases = @()
foreach ($site in $sites) {
    $metricsPath = Join-Path $report "$($site.id)/metrics.json"
    if (Test-Path -LiteralPath $metricsPath) {
        $entry = [ordered]@{id=$site.id;label=$site.label;finding=$site.finding;metrics=(Get-Content -LiteralPath $metricsPath -Raw | ConvertFrom-Json)}
        $selectionPath = Join-Path $report "$($site.id)/selection.json"
        if (Test-Path -LiteralPath $selectionPath) { $entry['selection'] = Get-Content -LiteralPath $selectionPath -Raw | ConvertFrom-Json }
        $cases += $entry
    }
}
$runs = @(Get-ChildItem -LiteralPath $report -Filter '*.memory.json' | ForEach-Object { Get-Content -LiteralPath $_.FullName -Raw | ConvertFrom-Json })
$peak = 0.0
foreach ($run in $runs) { $peak = [Math]::Max($peak, [Math]::Max($run.peakPrivateMiB,$run.peakWorkingSetMiB)) }
$baseline = Get-Content -LiteralPath (Join-Path $workspace 'build/reports/terrain-systems-2026-10-25/manifest.json') -Raw | ConvertFrom-Json
$sourceChecks = @($baseline.sources | Where-Object { $_.path.StartsWith('src/main/') } | ForEach-Object {
    $actual = (Get-FileHash -LiteralPath (Join-Path $workspace $_.path) -Algorithm SHA256).Hash
    [ordered]@{path=$_.path;sha256=$actual;unchanged=($actual -eq $_.sha256)}
})
$unchanged = @($sourceChecks | Where-Object { !$_.unchanged }).Count -eq 0
$manifest = [ordered]@{date='2026-10-25';referenceCount=$catalog.Count;references=$catalog;cases=$cases;runs=$runs;
    peakProcessTreeMiB=$peak;stopThresholdMiB=3840;generatorUnchangedSinceSystemsPass=$unchanged;sourceChecks=$sourceChecks;
    unitOrGameTestsRerun=$false;notes='Reference audit and offline preview tooling only. Screenshots are not calibrated DEM data.'}
$manifest | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $report 'manifest.json') -Encoding utf8
function Escape([string]$value) { [System.Net.WebUtility]::HtmlEncode($value) }
$referenceOptions = ''; $thumbnails = ''
foreach ($reference in $catalog) {
    $referenceOptions += "<option value='$($reference.index)'>$($reference.index). $(Escape $reference.label)</option>"
    $image = '../../../docs/' + $reference.path
    $thumbnails += "<figure><a href='$image'><img loading='lazy' src='$image' alt='$(Escape $reference.label)'></a><figcaption>$($reference.index). $(Escape $reference.label)</figcaption></figure>"
}
$caseOptions='';$evidence=''
foreach ($case in $cases) {
    $caseOptions += "<option value='$($case.id)'>$(Escape $case.label)</option>"
    $evidence += "<h3>$(Escape $case.label)</h3><p>$(Escape $case.finding)</p><div class='views'>"
    foreach ($spacing in @(64,16,4)) {
        $evidence += "<figure><a href='$($case.id)/relief-$spacing.png'><img class='generated' loading='lazy' src='$($case.id)/relief-$spacing.png' alt='Neutral relief'></a><figcaption>$($spacing*128)-block span · $spacing blocks/pixel</figcaption></figure>"
    }
    $evidence += '</div>'
}
$memoryRows = ''
foreach ($run in $runs) { $memoryRows += "<tr><td><a href='$($run.label).log'>$(Escape $run.label)</a></td><td>$($run.seconds)</td><td>$($run.peakPrivateMiB)</td><td>$($run.peakWorkingSetMiB)</td><td>$($run.exitCode)</td></tr>" }
$data = [ordered]@{references=$catalog;cases=$cases} | ConvertTo-Json -Depth 12 -Compress
$data = $data.Replace('<','\u003c')
$html = @"
<!doctype html><html lang='en'><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>
<title>Serilis mountain reference atlas</title><style>
body{margin:0;background:#111a21;color:#e5ecef;font:16px/1.6 system-ui,sans-serif}main{max-width:1380px;margin:auto;padding:32px 24px}a{color:#a5d3df}
h1{font-size:34px;line-height:1.2}h2{margin-top:38px}h3{font-size:18px}.subtle,figcaption{color:#b3c3cd}p{max-width:100ch}
.compare{display:grid;grid-template-columns:1.1fr 1fr;gap:20px}.views,.atlas{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:16px}
.generatedPair{display:grid;grid-template-columns:1fr 1fr;gap:12px}figure{margin:0;padding:12px;border-radius:10px;background:#1c2b35}
img{display:block;width:100%;height:420px;object-fit:contain;background:#14202a}.generated{image-rendering:pixelated}figcaption{font-size:14px;margin-top:10px}
.atlas img{height:220px}.views img{height:300px}.generatedPair img{height:300px}select{font:inherit;padding:8px;background:#223541;color:#eff5f8;border:1px solid #536875;border-radius:6px;max-width:100%}label{display:block;margin-bottom:10px}.controls{display:flex;gap:14px;flex-wrap:wrap;margin:20px 0}
.status{background:#223c3b;padding:16px;border-radius:8px}table{border-collapse:collapse;width:100%;font-size:14px}td,th{padding:8px;border-bottom:1px solid #3a4b57;text-align:left}
@media(max-width:850px){.compare,.generatedPair{grid-template-columns:1fr}.atlas,.views{grid-template-columns:repeat(2,minmax(0,1fr))}img{height:320px}}
</style><main><p class='subtle'>SERILIS / REFERENCE AUDIT / 25 OCTOBER 2026</p>
<h1>Mountain organisation across 21 real-world references</h1>
<p>Compare belts, mountain knots, divides, valleys and basins before judging snow or surface colour. The reference labels follow the user's list;
the screenshots have no common calibrated scale, season, projection or elevation data. Generated crops are analogues for inspection, not reconstructions.</p>
<p class='status'>$($catalog.Count) local references · $($cases.Count) generated sites at three physical spans · peak process-tree memory $peak MiB.
Generator source unchanged since the systems pass: $unchanged. No unit/GameTest rerun was needed for this reference/tooling-only pass.</p>
<p><a href='../../../docs/mountain-reference-comparisons.md'>Full observation matrix and implementation gaps</a> · <a href='manifest.json'>Metrics, commands and source checks</a> · <a href='../../../ROADMAP.md'>Roadmap</a></p>
<div class='controls'><label>Reference<br><select id='reference'>$referenceOptions</select></label><label>Generated site<br><select id='site'>$caseOptions</select></label>
<label>Physical crop<br><select id='spacing'><option value='64'>Belt: 8192 blocks</option><option value='16' selected>Massif: 2048 blocks</option><option value='4'>Local: 512 blocks</option></select></label></div>
<div class='compare'><figure><a id='referenceLink' href='../../../docs/references/mountains/ranges/01-range.png'><img id='referenceImage' src='../../../docs/references/mountains/ranges/01-range.png' alt='User reference'></a><figcaption id='referenceCaption'>1. Alps — user-provided screenshot</figcaption></figure>
<div><div class='generatedPair'><figure><a id='reliefLink' href='alpine/relief-16.png'><img class='generated' id='reliefImage' src='alpine/relief-16.png' alt='Generated neutral relief'></a><figcaption>Neutral relief / sampled water</figcaption></figure>
<figure><a id='surfaceLink' href='alpine/surface-16.png'><img class='generated' id='surfaceImage' src='alpine/surface-16.png' alt='Generated material mask'></a><figcaption>Actual surface classification, schematic colours</figcaption></figure></div><p id='metrics'></p><p id='finding'></p></div></div>
<p class='subtle'>Two larger crop levels use LoD heights; the 512-block crop uses exact column heights. All surface masks use the shared profile and actual spacing.
Each image is 128 × 128 samples; subpixel rivers/gullies can be missed. Grey off-map areas are clipping. Hillshade uses one light direction and clamping;
check additional lighting/profiles before attributing every visible band to terrain shape. Earth screenshot sizes are not matched to block spans.</p>
<h2>What should change next</h2><p>The main gap is regional organisation: coherent structural axes/spines, bends and branches, with independent catchments dividing them.
Folded rock materials alone do not build fold-mountain relief. Fault-block basin mosaics, worn uplands, volcanic plateaus and glacial coastal uplands need distinct organisation.
Closed folds and sharp fronts can be natural; arbitrary repeated ellipses, grid edges and a single universal alpine kernel are different problems.</p>
<h2>Generated evidence at all three scales</h2>$evidence
<h2>All 21 supplied references</h2><div class='atlas'>$thumbnails</div>
<h2>RAM and execution</h2><p>Jobs were sequential, with two active Java processors, 2 GiB preview heaps and a 3840 MiB process-tree stop threshold sampled every 500 ms.
These records cover the preview process tree, not total desktop RAM. No terrain algorithms, world dimensions or rock thicknesses were changed.</p>
<table><tr><th>Run / log</th><th>Seconds</th><th>Private MiB</th><th>Working-set MiB</th><th>Exit</th></tr>$memoryRows</table>
<script>const data=$data;
function update(){
const reference=data.references.find(r=>r.index===Number(document.getElementById('reference').value));
const scene=data.cases.find(c=>c.id===document.getElementById('site').value);
const spacing=Number(document.getElementById('spacing').value); const view=scene.metrics.views.find(v=>v.bpp===spacing);
const path='../../../docs/'+reference.path;
document.getElementById('referenceImage').src=path;document.getElementById('referenceLink').href=path;
document.getElementById('referenceCaption').textContent=reference.index+'. '+reference.label+' — user-provided screenshot; scale uncalibrated';
for(const type of ['relief','surface']){const target=scene.id+'/'+type+'-'+spacing+'.png';document.getElementById(type+'Image').src=target;document.getElementById(type+'Link').href=target;}
document.getElementById('metrics').textContent='Seed '+scene.metrics.seed+'; centre ('+scene.metrics.centreX+', '+scene.metrics.centreZ+'); '+view.spanBlocks+' blocks; '+view.sampling+'. Heights '+view.minHeight+' to '+view.maxHeight+'; '+view.wetSamples+'/'+view.validSamples+' sampled columns wet. Land mean temperature '+view.landMeanTemperature+' C, humidity '+view.landMeanHumidity+'.';
document.getElementById('finding').textContent=scene.finding;
}
for(const id of ['reference','site','spacing'])document.getElementById(id).addEventListener('change',update);update();
</script></main></html>
"@
[System.IO.File]::WriteAllText((Join-Path $report 'index.html'),$html)
[pscustomobject]@{report=(Join-Path $report 'index.html');references=$catalog.Count;sites=$cases.Count;peakMiB=$peak;generatorUnchanged=$unchanged}
