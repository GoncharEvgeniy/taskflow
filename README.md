# TaskFlow

A small task tracker built spec-first with Claude Code and GitHub Spec Kit:
Spring Boot 4 backend, React frontend, PostgreSQL, Docker, Kubernetes, GitHub Actions.

- specs/: one folder per feature (spec, plan, tasks)
- backend/, frontend/, notification-service/: the apps
- deploy/: Docker Compose, Kubernetes and monitoring files

## Run

You need Docker. Copy `deploy/docker/.env.example` to `deploy/docker/.env` and set a password in it. Then, from the repository root:

```bash
docker compose -f deploy/docker/docker-compose.yml up --build
```

Open <http://localhost:3000>.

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

Deploy by hand (skip this command if you use [Argo CD](#deploy-with-argo-cd)), then wait until every pod is `1/1 Running`:

```powershell
kubectl apply -k deploy/k8s/overlays/local
kubectl -n taskflow get pods -w
```

In a separate terminal run as Administrator, start `minikube tunnel` and leave it open. Then open <http://taskflow.localhost>.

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

## Test

You need Java 25, Node 26 and Docker running. The commands are for Git Bash on Windows, from the repository root; on Linux or macOS use `./mvnw`.

```bash
(cd backend && ./mvnw.cmd verify)
(cd frontend && npm ci && npm run lint && npm test)
```

After an API change, run `./mvnw.cmd verify` in backend/, then `npm run gen:api` in frontend/.

For a full walkthrough of the app, see the [projects quickstart](specs/001-projects/quickstart.md).

## Metrics

The backend publishes request, JVM and project metrics for Prometheus at <http://localhost:8080/actuator/prometheus>. They are not available through the frontend's address. [Backend metrics](specs/003-observability/contracts/metrics.md) lists the names that dashboards and alerts can rely on.
