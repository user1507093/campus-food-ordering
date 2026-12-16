﻿﻿﻿# 校园点餐接口冒烟测试
# 前置条件：后端已在 http://localhost:8080 启动，演示账号已初始化
# 用法：powershell -ExecutionPolicy Bypass -File scripts/api-smoke.ps1

$ErrorActionPreference = 'Continue'
$base = 'http://localhost:8080'
$tmp = $env:TEMP
$script:pass = 0
$script:fail = 0

function Check($name, $condition, $detail) {
  if ($condition) {
    Write-Output ("PASS  {0}  {1}" -f $name, $detail)
    $script:pass++
  } else {
    Write-Output ("FAIL  {0}  {1}" -f $name, $detail)
    $script:fail++
  }
}

function Request($method, $path, $file, $token) {
  $argv = @('-s', '-w', "`n__CODE__%{http_code}", '-X', $method)
  if ($token) {
    $argv += @('-H', "Authorization: Bearer $token")
  }
  if ($file) {
    $argv += @('-H', 'Content-Type: application/json', '--data-binary', "@$file")
  }
  $argv += "$base$path"
  $raw = & curl.exe @argv
  $text = ($raw -join "`n")
  $index = $text.LastIndexOf('__CODE__')
  return [pscustomobject]@{
    Code = [int]$text.Substring($index + 8).Trim()
    Body = $text.Substring(0, $index).Trim()
  }
}

function Json($body) {
  return $body | ConvertFrom-Json
}

function WriteJson($name, $content) {
  $path = Join-Path $tmp $name
  [IO.File]::WriteAllText($path, $content, (New-Object System.Text.UTF8Encoding($false)))
  return $path
}

# 1. 公开菜单
$dishes = Json (Request 'GET' '/api/dishes' $null $null).Body
Check '菜单接口' ($dishes.Count -ge 1) "共 $($dishes.Count) 道菜"

# 2. 顾客登录
$demoLogin = WriteJson 'smoke_demo_login.json' '{"username":"demo","password":"123456"}'
$demoSession = Json (Request 'POST' '/api/auth/login' $demoLogin $null).Body
$demoToken = $demoSession.token
Check '顾客登录' ([bool]$demoToken) "user=$($demoSession.user.username)"

# 3. 我的订单
$orders = Json (Request 'GET' '/api/orders?group=ALL&page=0&size=5' $null $demoToken).Body
Check '订单列表' ($orders.total -ge 0) "total=$($orders.total)"

# 4. 下单并取消（不产生支付）
$orderFile = WriteJson 'smoke_order.json' '{"items":[{"dishId":1,"count":1,"specKey":"default"}],"address":"一号宿舍楼下","pickupType":"PICKUP","remark":"冒烟测试"}'
$created = Json (Request 'POST' '/api/orders' $orderFile $demoToken).Body
Check '下单接口' ($created.id -gt 0 -and $created.status -eq 'PENDING_PAYMENT') "id=$($created.id) price=$($created.totalPrice)"

if ($created.id) {
  $cancelled = Json (Request 'POST' "/api/orders/$($created.id)/cancel" $null $demoToken).Body
  Check '取消订单' ($cancelled.status -eq 'CANCELLED') "id=$($cancelled.id) status=$($cancelled.status)"
}

# 5. 商家看板
$adminLogin = WriteJson 'smoke_admin_login.json' '{"username":"admin","password":"admin123"}'
$adminSession = Json (Request 'POST' '/api/auth/login' $adminLogin $null).Body
$stats = Json (Request 'GET' '/api/admin/stats' $null $adminSession.token).Body
Check '商家看板' ($null -ne $stats.todayOrders -and $null -ne $stats.todayRevenue) "orders=$($stats.todayOrders) revenue=$($stats.todayRevenue)"

Write-Output ''
Write-Output ("冒烟测试结果：PASS {0} / FAIL {1}" -f $script:pass, $script:fail)
if ($script:fail -gt 0) {
  exit 1
}
