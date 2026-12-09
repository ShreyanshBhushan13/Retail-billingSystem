$ErrorActionPreference = "Stop"
$secureKey = $null
$keyPointer = [IntPtr]::Zero
$plainKey = $null

try {
    $secureKey = Read-Host "Paste a fresh Gemini API key (input is hidden)" -AsSecureString
    if ($secureKey.Length -eq 0) {
        throw "No key was entered."
    }

    $keyPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureKey)
    $plainKey = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($keyPointer)
    [Environment]::SetEnvironmentVariable("GEMINI_API_KEY", $plainKey, "User")

    Write-Host "Gemini key saved to your Windows user environment. Open a new terminal before restarting the backend."
} catch {
    Write-Error "Could not save the Gemini key: $($_.Exception.Message)"
    exit 1
} finally {
    if ($keyPointer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($keyPointer)
    }
    if ($null -ne $secureKey) {
        $secureKey.Dispose()
    }
    $plainKey = $null
}
