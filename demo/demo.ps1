$a = "http://localhost:8081"   # instance A
$b = "http://localhost:8082"   # instance B
$requests = 200

function Run($label, $path, $id) {
    # Start from a cold cache and a zero database counter.
    curl.exe -s -X POST "$a/events/$id/evict" | Out-Null
    curl.exe -s -X POST "$a/stats/reset" | Out-Null

    Write-Host "=== $label ===" -ForegroundColor Cyan
    java "$PSScriptRoot\Load.java" $requests "$a/events/$id$path" "$b/events/$id$path"
    Start-Sleep -Milliseconds 500
    Write-Host "Database queries after $requests requests: " -NoNewline -ForegroundColor Yellow
    curl.exe -s "$a/stats"
    Write-Host ""
    Write-Host ""
}

Run "1. WITHOUT the starter: $requests requests hit an event that is not cached" "/unguarded" "E1"
Run "2. WITH @StampedeCache: the same $requests requests" "" "E2"