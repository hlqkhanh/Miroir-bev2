$ErrorActionPreference='Stop'
# This wrapper is only for the isolated localhost fixture guarded by the launcher.
$env:PIAPI_KEY='local-piapi-test-key'
$env:TRYON_PROVIDER='piapi'
$env:GEMINI_API_KEY='local-gemini-test-key'
$env:GROQ_API_KEY=''
$env:STYLIST_GENERATION_PROVIDER='gemini'
$env:GEMINI_EMBEDDING_RETRY_COUNT='0'
$env:GEMINI_EMBEDDING_MIN_INTERVAL_MS='0'
$env:MIROIR_TEST_PIAPI_URL='http://127.0.0.1:5020/api/v1'
$env:MIROIR_TEST_GEMINI_URL='http://127.0.0.1:5020/v1beta'
& (Join-Path $PSScriptRoot 'start-isolated-test.ps1')
