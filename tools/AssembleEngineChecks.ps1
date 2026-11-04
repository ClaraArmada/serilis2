param([string]$ReportDirectory = 'build/reports/engine-2026-10-27')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot/..").Path
$report = Join-Path $root $ReportDirectory
$engine = Get-Content -Raw (Join-Path $report 'engine-performance.json') | ConvertFrom-Json
$noise = Get-Content -Raw (Join-Path $report 'noise-current.json') | ConvertFrom-Json
$earth = Get-Content -Raw (Join-Path $report 'earth/metrics.json') | ConvertFrom-Json
$water = Get-Content -Raw (Join-Path $report 'water-regression/metrics.json') | ConvertFrom-Json
$client = Get-Content -LiteralPath (Join-Path $report 'client-smoke.txt') | Where-Object { $_.Trim() }
$tests = @{ tests=0; failures=0; errors=0 }
Get-ChildItem (Join-Path $root 'build/test-results/test/TEST-*.xml') | ForEach-Object {
    [xml]$suite = Get-Content $_.FullName
    $tests.tests += [int]$suite.testsuite.tests; $tests.failures += [int]$suite.testsuite.failures; $tests.errors += [int]$suite.testsuite.errors
}
$gameLog = Get-Content -Raw (Join-Path $root 'build/engine-validation-final.log')
$gamePassed = [regex]::Match($gameLog, 'All (\d+) required tests passed').Groups[1].Value
if($tests.failures -ne 0 -or $tests.errors -ne 0 -or [int]$gamePassed -lt 8) { throw 'Required engine tests did not pass.' }
foreach($scene in @('mountains','high-window','seam-east','seam-crossed','complete')) {
    if(!($client | Where-Object { $_ -match "^$scene .*arrived=true" })) { throw "Client scene did not confirm arrival: $scene" }
}
foreach($name in @('01-mountains','02-high-window','03-seam-east','04-seam-crossed')) {
    if(!(Test-Path -LiteralPath (Join-Path $report "screenshots/$name.png"))) { throw "Missing client screenshot: $name" }
}
$sources = @(
    'src/main/java/net/github/claraworlddom/serilis/common/world/SLChunkGenerator.java',
    'src/main/java/net/github/claraworlddom/serilis/common/world/tectonic/TerrainNoise.java',
    'src/main/java/net/github/claraworlddom/serilis/common/world/tectonic/WorldScales.java',
    'src/main/java/net/github/claraworlddom/serilis/common/world/tectonic/WorldShape.java',
    'src/main/java/net/github/claraworlddom/serilis/common/world/tectonic/SpawnSearch.java',
    'src/main/java/net/github/claraworlddom/serilis/client/lod/LodManager.java',
    'src/main/java/net/github/claraworlddom/serilis/client/lod/LodGpu.java',
    'src/main/java/net/github/claraworlddom/serilis/client/lod/LodObserved.java',
    'src/main/java/net/github/claraworlddom/serilis/client/preview/WorldSizeScreen.java',
    'src/main/java/net/github/claraworlddom/serilis/common/world/lod/TerrainLodSampler.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/LevelChunkMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/ServerLevelMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/VerticalLevelTicksMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/VerticalBlockTickMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/ServerChunkCacheAccessor.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/CubeRegionStorageMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/ChunkMapMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/client/RotatingSectionStorageMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/client/SerilisClientConfig.java',
    'src/main/java/net/github/claraworlddom/serilis/common/SerilisConfig.java',
    'src/main/java/net/github/claraworlddom/serilis/common/network/TerrainParamsPayload.java',
    'src/main/java/net/github/claraworlddom/serilis/common/network/SerilisNetwork.java',
    'src/main/java/net/github/claraworlddom/serilis/common/world/wrap/WrapEvents.java',
    'src/main/java/net/github/claraworlddom/serilis/client/preview/WorldTypeText.java',
    'src/main/java/net/github/claraworlddom/serilis/mixin/wrap/ServerLevelWrapMixin.java',
    'src/main/java/net/github/claraworlddom/serilis/common/world/tectonic/TectonicTerrain.java',
    'src/main/resources/data/serilis/worldgen/world_preset/terran.json',
    'src/main/resources/assets/serilis/lang/en_us.json',
    'src/main/resources/assets/serilis/shaders/core/lod.fsh'
)
$sources += Get-ChildItem (Join-Path $root 'src/main/java/net/github/claraworlddom/serilis/common/world/cubic') -Filter *.java | ForEach-Object { [IO.Path]::GetRelativePath($root,$_.FullName) }
$hashes = [ordered]@{}
foreach($source in $sources) { $hashes[$source] = (Get-FileHash -LiteralPath (Join-Path $root $source) -Algorithm SHA256).Hash }
$manifest = [ordered]@{
    scope='Engine, experimental cube persistence, circumference controls and mountain breadth; native cubic runtime remains unfinished'
    engine=$engine; noise=$noise; earth=$earth; water=$water; unitTests=$tests; requiredGameTestsPassed=$gamePassed
    clientScenes=$client; sourceSha256=$hashes
    limits=@('No native per-cube server subscriptions/networking or unbounded lighting','Vertex budget excludes other renderer resources','CPU microbenchmarks are not an FPS comparison','Large planets have bounded samples only','LoD join holes and cold generation stalls remain')
}
$manifest | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath (Join-Path $report 'manifest.json')
$clientText = [Net.WebUtility]::HtmlEncode(($client -join "`n"))
$traversal = [Math]::Round($engine.oldMedianMs / $engine.newMedianMs,2)
$noiseReduction = [Math]::Round((1-$noise.currentMedianMs/$noise.legacyMedianMs)*100,1)
$html = @"
<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">
<title>Engine and planet scale checks</title><style>
body{margin:0;background:#152027;color:#e5e9e9;font:16px/1.55 system-ui}main{max-width:1120px;margin:auto;padding:32px}
h1,h2{line-height:1.2}a{color:#9fcce1}.note{padding:18px;background:#273943;border-left:4px solid #d7b978}
.cards,.images{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:18px}.card{padding:18px;background:#21313b;border-radius:8px}
.card strong{display:block;font-size:28px}figure{margin:0}img{width:100%;display:block}figcaption{padding:8px 0;color:#bcc7cb}pre{white-space:pre-wrap;overflow-wrap:anywhere;padding:16px;background:#10191f;font-size:12px}
</style><main><h1>Engine and planet scale checks</h1>
<p>Work begun 27 October and continued 28 October 2026. Source hashes and raw metrics are in <a href="manifest.json">the manifest</a>.</p>
<p class="note"><b>Native cubic chunks are unfinished.</b> This pass adds an opt-in 3D section disk backend and improves section rendering/simulation. Server loading, tickets and networking still use whole columns; unbounded lighting, compaction and migration remain work. The experimental backend is disabled by default.</p>
<div class="cards"><div class="card"><strong>$($tests.tests) unit / $gamePassed server</strong>Passing tests; no unit failures or errors.</div>
<div class="card"><strong>$traversal×</strong>Entering-slab traversal in the CPU harness. $($engine.oldVisitedPerMove) to $($engine.newVisitedPerMove) visited cells per move.</div>
<div class="card"><strong>$noiseReduction% less time</strong>Noise microbenchmark, preserving sampled output bits. This is not an overall FPS claim.</div>
<div class="card"><strong>$($water.actualDryFaces) exposed dry faces</strong>Across $($water.checkedColumns) actual neighbouring columns. Existing river-step flags remain.</div></div>
<h2>Planet circumference and mountain breadth</h2><p>The size screen now accepts circumference only; legacy save geometry remains readable. Larger new planets have progressively broader ridges and massifs while height and block detail remain fixed. New generator revisions preserve old-world widths. Large sizes remain experimental.</p>
<p><a href="mountain-scales/index.html">Open paired mountain-scale previews</a> · <a href="earth/map.png">Earth-circumference sampled overview</a> · <a href="earth/metrics.json">Earth sample metrics</a></p>
<h2>Isolated client scenes</h2><p>The fixture reopens a cube-backed world, visits a mountain, moves vertically and travels across the seam. LoD work is bounded under deliberately small budgets. Frame intervals include cold generation, JFR recording and focus/driver caps; they are not a controlled FPS comparison. Some geometry joins/holes during refinement remain visible.</p>
<div class="images"><figure><img src="screenshots/01-mountains.png"><figcaption>Mountain fixture.</figcaption></figure>
<figure><img src="screenshots/02-high-window.png"><figcaption>Above the vertical render window.</figcaption></figure>
<figure><img src="screenshots/03-seam-east.png"><figcaption>Approaching the east/west seam.</figcaption></figure>
<figure><img src="screenshots/04-seam-crossed.png"><figcaption>After the seam crossing.</figcaption></figure></div>
<pre>$clientText</pre><p>Read <a href="../../../docs/engine-and-scale-checks.md">the engine notes</a> and the roadmap for implementation boundaries and pending validation.</p></main></html>
"@
[IO.File]::WriteAllText((Join-Path $report 'index.html'),$html)
Write-Output "Wrote $report/index.html and manifest.json"
