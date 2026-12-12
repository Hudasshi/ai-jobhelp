param(
    [Parameter(Mandatory = $true)][string]$RunDirectory,
    [Parameter(Mandatory = $true)]
    [ValidateSet('maven-final','maven-redis','http-revised','http-review','ui-review','ui-final','build-final')]
    [string]$Check
)

. (Join-Path $PSScriptRoot 'review-env.ps1') -RunDirectory $RunDirectory
$reviewChecks = @{
    'maven-final' = @{ Directory = 'backend'; Program = 'mvn.cmd'; Arguments = @('test') }
    'maven-redis' = @{ Directory = 'backend'; Program = 'mvn.cmd'; Arguments = @('test', '-Dtest=QuotaRedisReviewIT') }
    'http-revised' = @{ Directory = '.'; Program = 'node'; Arguments = @('backend/scripts/http-integration.mjs') }
    'http-review' = @{ Directory = '.'; Program = 'node'; Arguments = @('backend/scripts/http-review.mjs') }
    'ui-review' = @{ Directory = 'frontend'; Program = 'node'; Arguments = @('scripts/ui-review.mjs') }
    'ui-final' = @{ Directory = 'frontend'; Program = 'npm.cmd'; Arguments = @('run', 'smoke:ui') }
    'build-final' = @{ Directory = 'frontend'; Program = 'npm.cmd'; Arguments = @('run', 'build') }
}
$reviewSelection = $reviewChecks[$Check]
$reviewCheckDirectory = Join-Path $reviewProject $reviewSelection.Directory
$reviewLog = Join-Path $reviewRun ($Check + '.log')
if (Test-Path -LiteralPath $reviewLog) {
    $reviewLog = Join-Path $reviewRun ($Check + '-' + (Get-Date -Format 'HHmmss') + '.log')
}
$reviewStarted = Get-Date
$reviewExit = 1
$reviewPreviousErrorAction = $ErrorActionPreference
$reviewPreviousJavaOptions = $env:JAVA_TOOL_OPTIONS
try {
    Push-Location -LiteralPath $reviewCheckDirectory
    $ErrorActionPreference = 'Continue'
    $env:JAVA_TOOL_OPTIONS = '-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8'
    & $reviewSelection.Program @($reviewSelection.Arguments) *> $reviewLog
    $reviewExit = $LASTEXITCODE
} finally {
    Pop-Location
    $ErrorActionPreference = $reviewPreviousErrorAction
    $env:JAVA_TOOL_OPTIONS = $reviewPreviousJavaOptions
    [PSCustomObject]@{
        Command = $reviewSelection.Program + ' ' + ($reviewSelection.Arguments -join ' ')
        Directory = [IO.Path]::GetFullPath($reviewCheckDirectory)
        Started = $reviewStarted.ToString('o')
        Finished = (Get-Date).ToString('o')
        ExitCode = $reviewExit
        Log = $reviewLog
    } | ConvertTo-Json | Set-Content -LiteralPath ($reviewLog -replace '\.log$', '-result.json') -Encoding UTF8
}
Get-Content -LiteralPath $reviewLog -Encoding UTF8 -Tail 70
exit $reviewExit
