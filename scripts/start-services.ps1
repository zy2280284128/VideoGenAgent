# ============================================================
# 一键启动全部微服务（下游 → 上游）。
# 口径：默认【不挂载】SkyWalking Java 探针（agent），链路标识走手写 traceId
#       （X-Trace-Id 请求头 → MDC → Feign 透传 → 网关回写 → 日志）。
#       SkyWalking OAP + UI 服务端在 deploy/skywalking/docker-compose.yml 预留。
# 前置：先执行 mvn -DskipTests package 打出各模块 jar。
# 用法： .\scripts\start-services.ps1
# ============================================================
param(
    # 预留：将来若挂载探针，OAP gRPC 上报地址（11800）
    [string]$OapBackend = '192.168.0.50:11800'
)

$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot

# 日志目录：各服务标准输出 / 错误输出分别落盘，便于排查异常堆栈
$LogDir = Join-Path $Root 'storage\logs'
New-Item -ItemType Directory -Force -Path $LogDir | Out-Null

$services = @(
    @{ module = 'videogenagent-content';  name = 'videogenagent-content';  port = 8102 },
    @{ module = 'videogenagent-llm';      name = 'videogenagent-llm';      port = 8103 },
    @{ module = 'videogenagent-rag';      name = 'videogenagent-rag';      port = 8104 },
    @{ module = 'videogenagent-asset';    name = 'videogenagent-asset';    port = 8105 },
    @{ module = 'videogenagent-workflow'; name = 'videogenagent-workflow'; port = 8101 },
    @{ module = 'videogenagent-gateway';  name = 'videogenagent-gateway';  port = 8080 }
)

foreach ($s in $services) {
    $targetDir = Join-Path $Root $s.module
    $jar = Get-ChildItem (Join-Path $targetDir 'target') -Filter '*.jar' -ErrorAction SilentlyContinue |
        Where-Object { $_.Name -notlike '*-sources.*' } |
        Select-Object -First 1
    if (-not $jar) {
        Write-Warning "未找到 $($s.module) 的 jar，请先 mvn package。"
        continue
    }

    # 纯 java -jar 启动，不追加 -javaagent 探针参数
    $argList = @('-jar', $jar.FullName)

    $outLog = Join-Path $LogDir "$($s.name).out.log"
    $errLog = Join-Path $LogDir "$($s.name).err.log"
    Start-Process -FilePath 'java' -ArgumentList $argList -WorkingDirectory $targetDir `
        -RedirectStandardOutput $outLog -RedirectStandardError $errLog
    Write-Host "started $($s.name) :$($s.port)  日志: $outLog" -ForegroundColor Green
    Start-Sleep -Seconds 5
}

Write-Host "`n网关入口: http://127.0.0.1:8080" -ForegroundColor Cyan
