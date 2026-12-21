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

Deploy, then wait until every pod is `1/1 Running`:

```powershell
kubectl apply -k deploy/k8s/overlays/local
kubectl -n taskflow get pods -w
```

In a separate terminal run as Administrator, start `minikube tunnel` and leave it open. Then open <http://taskflow.localhost>. To pick up images that CI pushed later, run `kubectl -n taskflow rollout restart deploy/backend deploy/frontend`.

`minikube stop` and `minikube start` keep the cluster and its data. `minikube delete` removes everything, the database included; start again from "Create the cluster" after it.

## Test

You need Java 25, Node 26 and Docker running. The commands are for Git Bash on Windows, from the repository root; on Linux or macOS use `./mvnw`.

```bash
(cd backend && ./mvnw.cmd verify)
(cd frontend && npm ci && npm run lint && npm test)
```

After an API change, run `./mvnw.cmd verify` in backend/, then `npm run gen:api` in frontend/.

For a full walkthrough of the app, see the [projects quickstart](specs/001-projects/quickstart.md).
