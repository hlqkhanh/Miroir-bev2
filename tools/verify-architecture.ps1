$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$violations=[Collections.Generic.List[string]]::new()
$count=0
foreach($module in @('domain','application','controller','infrastructure','start')) {
 $folder=Join-Path $root "miroir-$module/src/main/java"
 foreach($file in Get-ChildItem -LiteralPath $folder -Filter '*.java' -Recurse) {
  $count++;$source=Get-Content -LiteralPath $file.FullName -Raw
  if($source -match '\b(?:UnitOfWork|MongoUnitOfWork)\b') { $violations.Add("$($file.Name): use native Spring transactions instead of the custom UnitOfWork") }
  if($source -match '\b(?:HttpField|InputField|TextInputDeserializer)\b') { $violations.Add("$($file.Name): generic input wrapper reintroduced") }
  if($source -match '\b(?:legacyInput|legacyFiles)\s*\(') { $violations.Add("$($file.Name): request command reconstructed as a legacy Map") }
  if($module -eq 'controller' -and $file.Name -like '*Controller.java' -and ($source -match '\.authenticate\s*\(' -or $source -match '@RequestHeader\([^)]*"Authorization"')) { $violations.Add("$($file.Name): controller must use method security and AuthenticationPrincipal") }
  if($module -eq 'controller' -and $file.Name -like '*Controller.java') {
   if($source -match '\bm\s*\(|\b(?:out|responses)\.send\s*\(|\bHttpResponses\b') { $violations.Add("$($file.Name): use typed ResultMessage responses instead of legacy response builders") }
   if($source -match 'ResponseEntity\s*<\s*String\s*>|ResultMessage\s*<\s*(?:Object|Map)\b') { $violations.Add("$($file.Name): HTTP JSON payload must have a concrete response type") }
  }
  if($module -eq 'controller' -and $file.Directory.Name -eq 'dto') {
   if($file.BaseName -notin @('CheckoutRequest','CheckoutRecipientRequest','CheckoutBuyNowItemRequest','CheckoutShippingRequest','PaymentWebhookRequest')) { $violations.Add("$($file.Name): duplicate input DTO; bind the application command/query directly") }
   if($source -match 'JsonCreator|\.fromLegacy\s*\(') { $violations.Add("$($file.Name): DTO bypasses direct Jackson field binding") }
   if($source -match 'JsonDeserialize|\b(?:toCommand|toQuery)\s*\(') { $violations.Add("$($file.Name): DTO must contain data only; use a mapper") }
   if($source -match 'record\s+\w+\s*\(\s*\w+(?:Command|Query)\s') { $violations.Add("$($file.Name): DTO wraps an application input instead of declaring HTTP fields") }
  }
  if($module -eq 'controller' -and $file.Directory.Name -eq 'mapper' -and $file.BaseName -notin @('CheckoutRequestMapper','PaymentWebhookMapper')) { $violations.Add("$($file.Name): mapper must have a transport conversion purpose") }
  foreach($match in [regex]::Matches($source,'(?m)^import\s+(?:static\s+)?([^;]+);')) {
   $import=$match.Groups[1].Value
   $allowed=switch($module) {
    'domain' { $import -match '^(java\.|javax\.crypto\.|com\.miroir\.domain\.)' }
    'application' { $import -match '^(java\.|javax\.crypto\.|org\.springframework\.transaction\.annotation\.|com\.miroir\.(application|domain)\.)' }
    'controller' { $import -notmatch '^com\.miroir\.(infrastructure|config)\.' }
    'infrastructure' { $import -notmatch '^com\.miroir\.(controller|config)\.' }
    default { $true }
   }
   if(!$allowed){$violations.Add("$($file.Name): forbidden dependency $import")}
  }
  if($module -eq 'application') {
   if($file.BaseName -in @('CheckoutUseCase','OrderSupport','CartSupport','ProductSupport','PaymentSupport','BillingSupport','IdentitySupport','ShopSupport','ReturnSupport','DisputeSupport') -and $source -match '\b(?:ReadStore|Store)\b') { $violations.Add("$($file.Name): typed business workflows must use typed repositories/query ports") }
   foreach($binding in [regex]::Matches($source,'\b(?:ReadStore|Store)\s+([A-Za-z_]\w*)')) {
    $name=[regex]::Escape($binding.Groups[1].Value)
    if($source -match ("\b"+$name+"\s*\.\s*(insert|update|delete)\s*\(")) { $violations.Add("$($file.Name): application writes the generic document Store") }
   }
   if($source -match 'com\.miroir\.(infrastructure|controller|config)\.') { $violations.Add("$($file.Name): application refers to an outer layer") }
  }
  if($module -eq 'controller' -and $source -match '\.store\s*\.') { $violations.Add("$($file.Name): controller calls persistence directly") }
  if($source -match 'new\s+ProcessBuilder|Runtime\.getRuntime\(\)\.exec|org\.graalvm|javax\.script') { $violations.Add("$($file.Name): embedded scripting or subprocess runtime") }
 }
}
if($violations.Count){$violations | Write-Output;throw 'Architecture verification failed'}
Write-Output "Architecture verified across $count Java source files."
