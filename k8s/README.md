# TripSaga on Minikube (Kubernetes + Kustomize)

Deploys the complete TripSaga stack in namespace `tripsaga`:
`mysql` (StatefulSet + 2Gi PVC), `rabbitmq` (`rabbitmq:3-management-alpine` + 1Gi PVC), `discovery-server`, `flight-service`, `hotel-service`, `payment-service`, `booking-service`, `notification-service`, `api-gateway`, and `frontend`.

## Prerequisites

- Docker Desktop (with built-in Kubernetes disabled)
- Minikube (`v1.39+`) and `kubectl`
- Root `.env` copied from `.env.example` with `DB_USERNAME=root`, `DB_PASSWORD`, `JWT_SECRET` (>= 32 bytes), `SEED_USER_*`, `SEED_ADMIN_*`, `RABBITMQ_USER`, `RABBITMQ_PASSWORD`

## Start Minikube

```powershell
minikube start --driver=docker --cpus=4 --memory=6144
kubectl config current-context   # should print: minikube
kubectl get nodes
```

## Deploy

```powershell
powershell -ExecutionPolicy Bypass -File scripts\minikube-deploy.ps1
```

## Check Pods, Services, and Logs

```powershell
kubectl get pods -n tripsaga
kubectl get svc -n tripsaga
kubectl logs -n tripsaga deployment/booking-service --tail=50
```

## Access Frontend

```powershell
kubectl port-forward -n tripsaga svc/frontend 5173:80
```

Open http://localhost:5173 (Nginx serves the React app and proxies `/api` to `http://api-gateway:8080`).

## RabbitMQ & Notification Verification

- Exchange: `tripsaga.events` (topic, durable)
- Routing keys: `booking.confirmed`, `booking.failed`
- Queues: `notification.booking` (bound to `booking.*`), `notification.booking.dlq` (DLX `tripsaga.dlx`)

```powershell
kubectl exec -n tripsaga deployment/rabbitmq -- rabbitmqctl list_queues name messages
kubectl exec -n tripsaga statefulset/mysql -- mysql -uroot -p<DB_PASSWORD> -e "SELECT id, booking_id, owner, type, message FROM notification_db.notification;"
```

## Resilience & Async Demos

- **Service-down resilience**: `kubectl scale deployment/payment-service -n tripsaga --replicas=0` -> `GET /flights` and login still work, bookings fail cleanly with compensation -> restore with `--replicas=1`.
- **Async queue recovery**: `kubectl scale deployment/notification-service -n tripsaga --replicas=0` -> create a booking (it still `CONFIRMED`s and queues the event in RabbitMQ) -> scale back to `--replicas=1` -> queued event is consumed into `notification_db`.

## Stop While Preserving Data

```powershell
minikube stop
```

## Troubleshooting

- **ImagePullBackOff**: Run `minikube image load tripsaga-<service>:latest` and verify `imagePullPolicy: IfNotPresent`.
- **CrashLoopBackOff**: Check `kubectl logs -n tripsaga <pod> --previous` and `kubectl describe pod -n tripsaga <pod>`.
- **Pending PVC**: Check `kubectl get pvc -n tripsaga` and `minikube status` (storage-provisioner addon).
- **OOMKilled**: Increase Minikube memory or container `resources.limits.memory` / `JAVA_OPTS -Xmx`.
