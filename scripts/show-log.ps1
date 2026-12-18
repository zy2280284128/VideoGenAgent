param([string]$Name)
Get-Content "D:\workplace\videogenagent\storage\logs\$Name.out.log" -Head 60
