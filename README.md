# TaskFlow

A small task tracker built spec-first with Claude Code and GitHub Spec Kit:
Spring Boot 4 backend, React frontend, PostgreSQL, Docker, Kubernetes, GitHub Actions.

- specs/: one folder per feature (spec, plan, tasks)
- backend/, frontend/, notification-service/: the apps
- deploy/: Docker Compose, Kubernetes and monitoring files

## Run

You need Docker. Copy `deploy/docker/.env.example` to `deploy/docker/.env` and set the three passwords in it. Then, from the repository root:

```bash
docker compose -f deploy/docker/docker-compose.yml up --build
```

Open <http://localhost:3000> and sign in as `alice` or `bob` with the `TEST_USER_PASSWORD` from `.env`. Each sees only their own projects. Projects from before the login belong to alice.

Keycloak, the login server, runs at <http://localhost:8180>. Sign in to its console as `admin` with the `KEYCLOAK_ADMIN_PASSWORD`. It runs in development mode and keeps everything inside its container:

- **A new container starts again from `deploy/k8s/base/keycloak/taskflow-realm.json`.** Everyone has to sign in again, and changes made in the console are gone. The projects stay.
- **A changed realm file or password needs a new container**, because Keycloak skips a realm that it already has:

  ```bash
  docker compose -f deploy/docker/docker-compose.yml up -d --force-recreate keycloak
  ```

- **alice's id in the realm file must never change.** The database refers to it.

A backend started outside Docker also needs these two settings:

```text
OIDC_ISSUER=http://localhost:8180/realms/taskflow
OIDC_JWKS=http://localhost:8180/realms/taskflow/protocol/openid-connect/certs
```

## Run on Kubernetes

You need Docker Desktop with 12 GB of memory for WSL (`memory=12GB` under `[wsl2]` in `%UserProfile%\.wslconfig`), minikube and kubectl. Stop the Compose stack first. The cluster runs the public images that CI pushes to GHCR from `main`. The commands are for PowerShell, from the repository root.

Create the cluster once:

```powershell
minikube start --driver=docker --cpus=4 --memory=10g
minikube addons enable ingress
minikube addons enable metrics-server
```

Create the namespace and the database Secret once. The Secret stays out of Git. Postgres takes its password from it only on its first start, so keep the Secret for as long as the database volume exists:

```powershell
kubectl create namespace taskflow
$dbPass = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(16))
kubectl -n taskflow create secret generic backend-secrets --from-literal=DB_USERNAME=taskflow --from-literal=DB_PASSWORD=$dbPass
```

Create the passwords for the login server once too, one for its user `admin` and one for the test users `alice` and `bob`. Keycloak does not start without them:

```powershell
$adminPass = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(12))
$testUserPass = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(12))
kubectl -n taskflow create secret generic keycloak-secrets --from-literal=KC_BOOTSTRAP_ADMIN_PASSWORD=$adminPass --from-literal=TEST_USER_PASSWORD=$testUserPass
```

Install the [monitoring stack](#monitoring) next. The app's manifests include a ServiceMonitor and an alert, which the cluster does not accept without it.

Deploy by hand (skip this command if you use [Argo CD](#deploy-with-argo-cd)), then wait until every pod is `1/1 Running`:

```powershell
kubectl apply -k deploy/k8s/overlays/local
kubectl -n taskflow get pods -w
```

In a separate terminal run as Administrator, start `minikube tunnel` and leave it open. Then open <http://taskflow.localhost> and sign in as `alice` or `bob`. This prints their password; use the key `KC_BOOTSTRAP_ADMIN_PASSWORD` for the user `admin` at <http://keycloak.localhost>:

```powershell
$b64 = kubectl -n taskflow get secret keycloak-secrets -o jsonpath="{.data.TEST_USER_PASSWORD}"
[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b64))
```

When the Keycloak pod restarts, everyone has to sign in again. The projects stay.

The overlay `deploy/k8s/overlays/prod` is not ready for real users: it would run Keycloak in development mode with the test users, and the realm file does not list its address.

`minikube stop` and `minikube start` keep the cluster and its data. `minikube delete` removes everything, the database included; start again from "Create the cluster" after it.

### Deploy with Argo CD

Argo CD runs in the cluster and keeps it matching `deploy/k8s/overlays/local` on `main`. After a merge, CI builds the images and, once the release is approved in GitHub Actions, commits their tag to the overlays. Argo CD picks that up within a few minutes.

Install it once, after creating the namespace and Secret above:

```powershell
kubectl create namespace argocd
kubectl apply -n argocd --server-side --force-conflicts -f https://raw.githubusercontent.com/argoproj/argo-cd/v3.6.7/manifests/install.yaml
kubectl -n argocd rollout status deploy/argocd-server
```

Get the initial password for the user `admin`:

```powershell
$b64 = kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath="{.data.password}"
[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b64))
```

Open the UI at <https://localhost:8443> while this runs in its own terminal, and accept the self-signed certificate:

```powershell
kubectl -n argocd port-forward svc/argocd-server 8443:443
```

Change the password under User Info, then delete the initial one:

```powershell
kubectl -n argocd delete secret argocd-initial-admin-secret
```

Tell Argo CD what to deploy, once:

```powershell
kubectl apply -f deploy/argocd/taskflow.yaml
```

From then on, change the cluster through Git:

- **Hand edits don't stick.** Argo CD reverts changes made with `kubectl apply` or `kubectl set image`.
- **Roll back with a revert.** Revert the latest `deploy: <sha>` commit in a pull request and merge it. Argo CD's own rollback doesn't work while auto-sync is on.
- **Don't roll back to a version from before the login** unless you accept that it has none: everyone who can open it sees and can change alice's projects.

## Test

You need Java 25, Node 26 and Docker running. The commands are for Git Bash on Windows, from the repository root; on Linux or macOS use `./mvnw`.

```bash
(cd backend && ./mvnw.cmd verify)
(cd frontend && npm ci && npm run lint && npm test && sh image.test.sh)
```

After an API change, run `./mvnw.cmd verify` in backend/, then `npm run gen:api` in frontend/.

For a full walkthrough of the app, see the [projects quickstart](specs/001-projects/quickstart.md) and the [login quickstart](specs/004-auth/quickstart.md).

## Metrics

The backend publishes request, JVM and project metrics for Prometheus at <http://localhost:8080/actuator/prometheus>. They are not available through the frontend's address. [Backend metrics](specs/003-observability/contracts/metrics.md) lists the names that dashboards and alerts can rely on.

## Monitoring

Prometheus collects the backend's metrics every 15 seconds and Grafana shows them. Both come from the kube-prometheus-stack chart, so you also need Helm. The ServiceMonitor, the alert and the dashboards are part of `deploy/k8s/base` and arrive with the app.

The cluster needs the 4 CPUs and 10 GB from "Create the cluster". Raise the limits of a smaller one, without losing its data:

```powershell
docker update --cpus 4 --memory 10g --memory-swap 10g minikube
```

Create the namespace and the Grafana login once:

```powershell
kubectl create namespace monitoring
$grafanaPass = [Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(12))
kubectl -n monitoring create secret generic grafana-admin --from-literal=admin-user=admin --from-literal=admin-password=$grafanaPass
```

Install the stack. Run the same command again after changing `deploy/monitoring/values.yaml`:

```powershell
helm upgrade --install monitoring kube-prometheus-stack --repo https://prometheus-community.github.io/helm-charts --version 96.9.5 -n monitoring -f deploy/monitoring/values.yaml --wait --timeout 10m
```

With `minikube tunnel` running, open <http://grafana.localhost> and sign in as `admin`. This prints the password:

```powershell
$b64 = kubectl -n monitoring get secret grafana-admin -o jsonpath="{.data.admin-password}"
[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($b64))
```

- **TaskFlow API** shows requests, errors and response times for each operation, and the number of projects created.
- **JVM (Micrometer)** shows memory, garbage collection and threads. It is dashboard [4701](https://grafana.com/grafana/dashboards/4701), revision 10, from grafana.com. Its Utilisation and JVM Process Memory panels stay empty, because the backend does not publish those metrics.

Change a dashboard in `deploy/k8s/base/dashboards`; Grafana does not save edits to them.

The alert `TaskflowHighErrorRate` fires when more than 5% of API requests have failed with a server error for 5 minutes. See it, and whether the backend is being read, in Prometheus at <http://localhost:9090> while this runs:

```powershell
kubectl -n monitoring port-forward svc/monitoring-kube-prometheus-prometheus 9090:9090
```

Alerts are not sent anywhere yet.

To uninstall the stack, delete Prometheus and Alertmanager first, while their operator still runs to clean up after them:

```powershell
kubectl -n monitoring delete prometheus,alertmanager --all
```

```powershell
helm uninstall monitoring -n monitoring
```

The app, the login and the dashboards stay, but the collected metrics are lost. If you skipped the first command and Prometheus is missing after a new install, run the install command again.
