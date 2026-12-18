# ============================================================
# 端到端自检：启动全部服务 → 提交生成任务 → 轮询至 DONE → 输出结果
# 在单个会话内完成，避免后台进程被跨会话回收。
# ============================================================
$ErrorActionPreference = 'Continue'
$root = 'D:\workplace\videogenagent'

# 1. 清理旧进程
Get-NetTCPConnection -LocalPort 8102,8103,8104,8105,8101,8080 -State Listen -ErrorAction SilentlyContinue |
    ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue }
Start-Sleep -Seconds 3

$services = @(
    @{ m = 'videogenagent-content';  p = 8102 },
    @{ m = 'videogenagent-llm';      p = 8103 },
    @{ m = 'videogenagent-rag';       p = 8104 },
    @{ m = 'videogenagent-asset';     p = 8105 },
    @{ m = 'videogenagent-workflow';  p = 8101 },
    @{ m = 'videogenagent-gateway';  p = 8080 }
)

# 2. 启动并等待就绪
foreach ($s in $services) {
    $jar = Join-Path $root "$($s.m)\target\$($s.m)-1.0.0.jar"
    Start-Process -FilePath 'java' -ArgumentList "-jar", "`"$jar`"" `
        -WorkingDirectory (Join-Path $root $s.m) `
        -RedirectStandardOutput (Join-Path $root "storage\logs\$($s.m).out.log") `
        -RedirectStandardError (Join-Path $root "storage\logs\$($s.m).err.log")
    for ($i = 0; $i -lt 25; $i++) {
        Start-Sleep -Seconds 3
        if ((Test-NetConnection 127.0.0.1 -Port $s.p -WarningAction SilentlyContinue).TcpTestSucceeded) {
            Write-Host "$($s.m) :$($s.p) OK" -ForegroundColor Green
            break
        }
    }
}

# 3. 提交任务
$resp = Invoke-RestMethod -Uri 'http://127.0.0.1:8080/workflow/run' -Method Post `
    -ContentType 'application/json' -Body '{"synopsis":"小猪小猫打架"}' -TimeoutSec 30
$taskId = $resp.data.taskId
Write-Host "taskId=$taskId" -ForegroundColor Cyan

# 4. 轮询（1.8B 小模型三段约 2～3 分钟，窗口放宽到 400s）
$task = $null
for ($i = 0; $i -lt 40; $i++) {
    Start-Sleep -Seconds 10
    $task = Invoke-RestMethod -Uri "http://127.0.0.1:8080/workflow/task/$taskId" -TimeoutSec 20
    Write-Host "[$i] $($task.data.status) - $($task.data.message) - tokens=$($task.data.totalTokens) toolCalls=$($task.data.toolCalls)"
    if ($task.data.status -in 'DONE', 'FAILED') { break }
}

# 5. 输出结果
Write-Host "`n=== 聚合结果 ===" -ForegroundColor Yellow
$task.data.result | ConvertTo-Json -Depth 6
