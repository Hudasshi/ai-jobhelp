param(
    [Parameter(Mandatory = $true)][string]$RunDirectory,
    [switch]$Prepare
)

$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$OutputEncoding = [System.Text.UTF8Encoding]::new($false)
$reviewProject = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..\..'))
$reviewRun = [System.IO.Path]::GetFullPath($RunDirectory).TrimEnd('\', '/')
if (-not $reviewRun.StartsWith($reviewProject + '\', [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Review artifacts must be inside this project.'
}

# Never initialize an existing schema. Every review uses a new database.
$reviewSchema = 'ai_jobs_review_' + ([System.IO.Path]::GetFileName($reviewRun) -replace '[^a-zA-Z0-9]', '_')
if ($reviewSchema -notmatch '^ai_jobs_review_[a-zA-Z0-9_]{6,40}$') {
    throw "Invalid isolated schema name: $reviewSchema (run directory: $reviewRun)."
}
$env:JAVA_HOME = 'C:\Program Files\Microsoft\jdk-21.0.12.101-hotspot'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
$env:DB_URL = "jdbc:mysql://127.0.0.1:3306/${reviewSchema}?useUnicode=true&characterEncoding=UTF-8&useSSL=false&serverTimezone=Asia/Shanghai"
$env:DB_USERNAME = if ($env:DB_USERNAME) { $env:DB_USERNAME } else { 'root' }
$reviewYaml = Get-Content -LiteralPath (Join-Path $reviewProject 'backend\src\main\resources\application.yml') -Raw -Encoding UTF8
if (-not $env:DB_PASSWORD) {
    $reviewPasswordMatch = [regex]::Match($reviewYaml, '(?m)^\s+password:\s*["'']?\$\{DB_PASSWORD:([^}\r\n]*)\}')
    if (-not $reviewPasswordMatch.Success) { throw 'Set DB_PASSWORD in the environment before preparing a review database.' }
    $env:DB_PASSWORD = $reviewPasswordMatch.Groups[1].Value
}
$env:AI_MOCK_MODE = 'always'
$env:AI_API_KEY = 'review-unused-local-only'
$env:AI_BASE_URL = 'http://127.0.0.1:18089/v1'
$env:SPRING_PROFILES_ACTIVE = 'review'
$env:APP_MAINTENANCE_ENABLED = 'false'
$env:REDIS_HOST = '127.0.0.1'
$env:REDIS_PORT = '6389'
$env:REDIS_DATABASE = '0'
$env:FILE_UPLOAD_DIR = Join-Path $reviewRun 'uploads'
$env:JWT_SECRET = 'review-only-20261109-0123456789abcdef0123456789abcdef'
$env:JOBHELPER_REVIEW_SCHEMA = $reviewSchema
$env:JOBHELPER_REVIEW_RUN = $reviewRun

if ($Prepare) {
    New-Item -ItemType Directory -Path $reviewRun -Force | Out-Null
    New-Item -ItemType Directory -Path $env:FILE_UPLOAD_DIR -Force | Out-Null
    $reviewOldMysqlPassword = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $env:DB_PASSWORD
        $reviewCount = & mysql.exe --host=127.0.0.1 --port=3306 --user=$env:DB_USERNAME --batch --skip-column-names --execute="SELECT COUNT(*) FROM information_schema.SCHEMATA WHERE SCHEMA_NAME='$reviewSchema'"
        if ($LASTEXITCODE -ne 0) { throw 'Cannot connect to local MySQL; no schema was initialized.' }
        if ([int]$reviewCount -ne 0) { throw 'Isolated schema already exists; refusing to reset it. Choose a new run directory.' }
        $reviewDdl = Get-Content -LiteralPath (Join-Path $reviewProject 'sql\02-create-tables.sql') -Raw -Encoding UTF8
        $reviewSeeds = Get-Content -LiteralPath (Join-Path $reviewProject 'sql\03-init-data.sql') -Raw -Encoding UTF8
        $reviewSql = "CREATE DATABASE ``$reviewSchema`` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;`n" +
            ($reviewDdl -replace '\bai_jobs\b', $reviewSchema) + "`n" +
            ($reviewSeeds -replace '\bai_jobs\b', $reviewSchema)
        $reviewSql | & mysql.exe --host=127.0.0.1 --port=3306 --user=$env:DB_USERNAME --default-character-set=utf8mb4 --batch
        if ($LASTEXITCODE -ne 0) { throw 'Isolated database initialization failed; see the preparation log.' }
        $reviewSources = Get-ChildItem -LiteralPath (Join-Path $reviewProject 'backend\src\main'), (Join-Path $reviewProject 'frontend\src') -Recurse -File
        $reviewSources | ForEach-Object {
            [PSCustomObject]@{ Path = $_.FullName.Substring($reviewProject.Length + 1); SHA256 = (Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash }
        } | ConvertTo-Json -Depth 3 | Set-Content -LiteralPath (Join-Path $reviewRun 'production-source-baseline.json') -Encoding UTF8
        [PSCustomObject]@{ Schema = $reviewSchema; DatabaseHost = '127.0.0.1:3306'; Redis = '127.0.0.1:6389/0'; AiMode = 'always'; CreatedAt = (Get-Date -Format o) } |
            ConvertTo-Json | Set-Content -LiteralPath (Join-Path $reviewRun 'environment.json') -Encoding UTF8
        Write-Output "Prepared new isolated schema: $reviewSchema (11 tables). AI is forced local; no real provider is permitted."
    } finally {
        $env:MYSQL_PWD = $reviewOldMysqlPassword
    }
}
