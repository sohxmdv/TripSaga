<#
.SYNOPSIS
  Builds TripSaga images, loads them into Minikube, creates/updates the tripsaga-env Secret
  from .env (without printing secrets), and deploys the stack with Kustomize.
#>
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
Push-Location $Root

try {
  Write-Host '1. Checking Minikube status...'
  $mkStatus = minikube status --format '{{.Host}}' 2>$null
  if ($mkStatus -ne 'Running') {
    Write-Host 'Minikube is not running. Start it first: minikube start --driver=docker --cpus=4 --memory=6144' -ForegroundColor Red
    exit 1
  }

  Write-Host '2. Verifying kubectl context...'
  $ctx = (kubectl config current-context).Trim()
  if ($ctx -ne 'minikube') {
    Write-Host "Expected kubectl context 'minikube', got '$ctx'. Run: kubectl config use-context minikube" -ForegroundColor Red
    exit 1
  }

  $envFile = Join-Path $Root '.env'
  if (-not (Test-Path $envFile)) {
    Write-Host 'Missing root .env file. Copy .env.example to .env and fill in values.' -ForegroundColor Red
    exit 1
  }

  Write-Host '3. Building custom application images with docker compose build...'
  docker compose build
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

  $images = @(
    'tripsaga-discovery-server:latest',
    'tripsaga-flight-service:latest',
    'tripsaga-hotel-service:latest',
    'tripsaga-payment-service:latest',
    'tripsaga-booking-service:latest',
    'tripsaga-notification-service:latest',
    'tripsaga-api-gateway:latest',
    'tripsaga-frontend:latest'
  )

  Write-Host '4. Loading images into Minikube...'
  foreach ($img in $images) {
    Write-Host "  loading $img"
    minikube image load $img
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
  }

  Write-Host '5. Ensuring namespace tripsaga and secret tripsaga-env...'
  kubectl apply -f k8s/namespace.yaml | Out-Null
  kubectl create secret generic tripsaga-env -n tripsaga --from-env-file="$envFile" --dry-run=client -o yaml | kubectl apply -f - | Out-Null
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

  Write-Host '6. Applying Kubernetes manifests (kubectl apply -k k8s/)...'
  kubectl apply -k k8s/
  if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

  Write-Host '7. Waiting for workloads to become ready...'
  kubectl rollout status statefulset/mysql -n tripsaga --timeout=180s
  $deployments = @(
    'rabbitmq', 'discovery-server', 'flight-service', 'hotel-service',
    'payment-service', 'booking-service', 'notification-service', 'api-gateway', 'frontend'
  )
  foreach ($d in $deployments) {
    kubectl rollout status "deployment/$d" -n tripsaga --timeout=240s
    if ($LASTEXITCODE -ne 0) {
      Write-Host "FAILED waiting for deployment/$d" -ForegroundColor Red
      kubectl logs -n tripsaga "deployment/$d" --tail=20
      exit 1
    }
  }

  Write-Host "`nAll TripSaga workloads are Ready in namespace tripsaga." -ForegroundColor Green
  Write-Host 'Open the UI: kubectl port-forward -n tripsaga svc/frontend 5173:80'
} finally {
  Pop-Location
}
