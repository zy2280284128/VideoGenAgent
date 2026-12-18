# 停止全部 videogenagent 微服务进程
$ports = @(8080, 8101, 8102, 8103, 8104, 8105)
foreach ($port in $ports) {
    $conns = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue
    foreach ($c in $conns) {
        Stop-Process -Id $c.OwningProcess -Force -ErrorAction SilentlyContinue
        Write-Host "stopped port $port (pid $($c.OwningProcess))"
    }
}
Write-Host 'done'
