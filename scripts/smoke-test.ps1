$ErrorActionPreference = "Stop"
$BaseUrl = "http://localhost:8080"
$RunId = Get-Date -Format "ddHHmmss"

$AliceUser = "alice_$RunId"
$BobUser   = "bob_$RunId"

Write-Host "`n=== 1. Registering $AliceUser and $BobUser ===" -ForegroundColor Cyan
Invoke-RestMethod -Method Post -Uri "$BaseUrl/auth/register" -ContentType "application/json" -Body (@{
    username = $AliceUser; password = "Password123"; email = "$AliceUser@upay.com"
    fullName = "Alice Test"; phone = "91$RunId"
} | ConvertTo-Json) | Out-Null

Invoke-RestMethod -Method Post -Uri "$BaseUrl/auth/register" -ContentType "application/json" -Body (@{
    username = $BobUser; password = "Password123"; email = "$BobUser@upay.com"
    fullName = "Bob Test"; phone = "92$RunId"
} | ConvertTo-Json) | Out-Null

Write-Host "=== 2. Logging in & Capturing JWTs ===" -ForegroundColor Cyan
$AliceToken = (Invoke-RestMethod -Method Post -Uri "$BaseUrl/auth/login" -ContentType "application/json" -Body (@{
    username = $AliceUser; password = "Password123"
} | ConvertTo-Json)).accessToken

$BobToken = (Invoke-RestMethod -Method Post -Uri "$BaseUrl/auth/login" -ContentType "application/json" -Body (@{
    username = $BobUser; password = "Password123"
} | ConvertTo-Json)).accessToken

$AliceHeaders = @{ Authorization = "Bearer $AliceToken" }
$BobHeaders   = @{ Authorization = "Bearer $BobToken" }

$BobProfile = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/users/me" -Headers $BobHeaders
$BobId = $BobProfile.id
Write-Host "Bob User ID: $BobId"

Write-Host "=== 3. Creating Accounts (Alice: 5000 INR, Bob: 1000 INR) ===" -ForegroundColor Cyan
$AliceAcc = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/accounts" -Headers $AliceHeaders -ContentType "application/json" -Body (@{
    currency = "INR"; initialBalance = 5000.00
} | ConvertTo-Json)
$BobAcc = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/accounts" -Headers $BobHeaders -ContentType "application/json" -Body (@{
    currency = "INR"; initialBalance = 1000.00
} | ConvertTo-Json)
Write-Host "Alice Acc: $($AliceAcc.accountNumber) ($($AliceAcc.balance)) | Bob Acc: $($BobAcc.accountNumber) ($($BobAcc.balance))"

Write-Host "=== 4. Happy-Path SAGA Transfer (1500 INR Alice -> Bob) ===" -ForegroundColor Cyan
$IdemKey1 = "idem-$RunId-01"
$TransferHeaders = @{ Authorization = "Bearer $AliceToken"; "Idempotency-Key" = $IdemKey1 }
$Txn1 = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/ledger/transactions" -Headers $TransferHeaders -ContentType "application/json" -Body (@{
    type = "TRANSFER"; amount = 1500.00; currency = "INR"; toUser = $BobId
} | ConvertTo-Json)
Write-Host "Submitted Txn $($Txn1.txnId) -> Status: $($Txn1.status)"

# Poll ledger until PROCESSED
$Status1 = "PENDING"
for ($i = 0; $i -lt 15; $i++) {
    Start-Sleep -Seconds 1
    $Ledger1 = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/ledger/transactions/$($Txn1.txnId)" -Headers $AliceHeaders
    $Status1 = $Ledger1.txnProcessed
    if ($Status1 -ne "PENDING") { break }
}
Write-Host "Final Txn1 Status: $Status1" -ForegroundColor Green

$AliceAfter = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/accounts/me" -Headers $AliceHeaders
$BobAfter   = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/accounts/me" -Headers $BobHeaders
Write-Host "Balances After Transfer -> Alice: $($AliceAfter.balance) (expected 3500) | Bob: $($BobAfter.balance) (expected 2500)"

Write-Host "=== 5. Idempotency Replay Check (Same Idempotency-Key) ===" -ForegroundColor Cyan
$DupTxn = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/ledger/transactions" -Headers $TransferHeaders -ContentType "application/json" -Body (@{
    type = "TRANSFER"; amount = 1500.00; currency = "INR"; toUser = $BobId
} | ConvertTo-Json)
Write-Host "Replay Response Status: $($DupTxn.status) (expected DUPLICATE)" -ForegroundColor Yellow

Write-Host "=== 6. SAGA Failure / Rollback Check (Insufficient Funds: 99999 INR) ===" -ForegroundColor Cyan
$FailHeaders = @{ Authorization = "Bearer $AliceToken"; "Idempotency-Key" = "idem-$RunId-02" }
$Txn2 = Invoke-RestMethod -Method Post -Uri "$BaseUrl/api/ledger/transactions" -Headers $FailHeaders -ContentType "application/json" -Body (@{
    type = "TRANSFER"; amount = 99999.00; currency = "INR"; toUser = $BobId
} | ConvertTo-Json)

$Ledger2 = $null
for ($i = 0; $i -lt 15; $i++) {
    Start-Sleep -Seconds 1
    $Ledger2 = Invoke-RestMethod -Method Get -Uri "$BaseUrl/api/ledger/transactions/$($Txn2.txnId)" -Headers $AliceHeaders
    if ($Ledger2.txnProcessed -ne "PENDING") { break }
}
Write-Host "Final Txn2 Status: $($Ledger2.txnProcessed) | Reason: $($Ledger2.failedReason)" -ForegroundColor Red
Write-Host "`nSmoke test complete! Inspect Kafka messages live at http://localhost:8090`n" -ForegroundColor Green