![alt text](image.png)


## Project Structure 
```
MiniBankingApp/
├── src/main/java/banking/
│   ├── Bank.java                 ← main entry point, defines all API routes
│   ├── BankManagement.java       ← business logic (create account, transfer, etc.)
│   └── DBConnection.java         ← handles MySQL connection
├── pom.xml                       ← Maven config, lists all dependencies
├── Dockerfile                    ← instructions to build the Docker image
├── kind-config.yaml              ← kind cluster config with port mapping
├── init.sql                      ← SQL to create the database table
└── k8s/                          ← all Kubernetes config files
    ├── namespace.yaml            ← isolated space for our app inside K8s
    ├── secret.yaml               ← stores sensitive values like DB password
    ├── mysql-pvc.yaml            ← persistent storage for MySQL data
    ├── mysql-configmap.yaml      ← stores the init.sql script for MySQL
    ├── mysql-deployment.yaml     ← runs the MySQL container
    ├── mysql-service.yaml        ← lets other pods talk to MySQL
    ├── api-deployment.yaml       ← runs the banking API container
    ├── api-service.yaml          ← exposes the API inside the cluster
    └── ingress.yaml              ← exposes the API to the outside world
```

## Running with Kubernetes (kind)

### Prerequisites

Install the following tools before starting:

- [Docker](https://docs.docker.com/get-docker/)
- [kind](https://kind.sigs.k8s.io/docs/user/quick-start/)
- [kubectl](https://kubernetes.io/docs/tasks/tools/)

---

### 1. Create the cluster with Ingress support

First, create a `kind-config.yaml` file:

```yaml
kind: Cluster
apiVersion: kind.x-k8s.io/v1alpha4
nodes:
  - role: control-plane
    extraPortMappings:
      - containerPort: 80
        hostPort: 80
        protocol: TCP
```

Then create the cluster using that config:

```bash
kind create cluster --name banking-cluster --config kind-config.yaml
```

### 2. Install NGINX Ingress Controller

```bash
kubectl apply -f https://raw.githubusercontent.com/kubernetes/ingress-nginx/main/deploy/static/provider/kind/deploy.yaml
```

Wait for it to be ready:

```bash
kubectl wait --namespace ingress-nginx \
  --for=condition=ready pod \
  --selector=app.kubernetes.io/component=controller \
  --timeout=90s
```

### 3. Build the Docker image

```bash
docker build -t banking-api:1.0.0 .
```

### 4. Load image into the kind cluster

> kind doesn't use your local Docker daemon directly, so you need to load the image manually.

```bash
kind load docker-image banking-api:1.0.0 --name banking-cluster
```

### 5. Apply all manifests in order

```bash
kubectl apply -f k8s/namespace.yaml
kubectl apply -f k8s/secret.yaml
kubectl apply -f k8s/mysql-pvc.yaml
kubectl apply -f k8s/mysql-configmap.yaml
kubectl apply -f k8s/mysql-deployment.yaml
kubectl apply -f k8s/mysql-service.yaml
```

Wait for MySQL to be ready before deploying the API:

```bash
kubectl rollout status deployment/mysql -n banking
```

Then deploy the API:

```bash
kubectl apply -f k8s/api-deployment.yaml
kubectl apply -f k8s/api-service.yaml
kubectl apply -f k8s/ingress.yaml
kubectl rollout status deployment/banking-api -n banking
```

### 6. Access the API

The API is now available at `http://localhost` — standard port 80, exactly like production.

#### Health check
```bash
curl http://localhost/health
```

#### Create an account
```bash
curl -X POST http://localhost/api/accounts \
     -H "Content-Type: application/json" \
     -d '{"name":"alice","passCode":1234}'
```

#### Login
```bash
curl -X POST http://localhost/api/accounts/login \
     -H "Content-Type: application/json" \
     -d '{"name":"alice","passCode":1234}'
```

#### Get balance
```bash
# replace 1 with the accountNo returned from login
curl http://localhost/api/accounts/1/balance
```

#### Transfer money
```bash
curl -X POST http://localhost/api/transfers \
     -H "Content-Type: application/json" \
     -d '{"senderAc":1,"receiverAc":2,"amount":200}'
```

#### List all accounts
```bash
curl http://localhost/api/accounts
```

---

### Useful commands while learning

| Command | What it does |
|---|---|
| `kubectl get all -n banking` | See every resource in the namespace |
| `kubectl logs -l app=banking-api -n banking` | Stream API logs |
| `kubectl exec -it deploy/mysql -n banking -- mysql -uroot -psecret BANK` | Open a MySQL shell |
| `kubectl describe pod <pod-name> -n banking` | Debug a specific pod |

### 7. Scale the API

```bash
kubectl scale deployment banking-api --replicas=3 -n banking
```

### 8. Tear down

```bash
kind delete cluster --name banking-cluster
```

---

### Why not `port-forward` or `NodePort`?

| Approach | When to use |
|---|---|
| `port-forward` | Quick one-off debugging only |
| `NodePort` | Simple local testing, not production-like |
| `Ingress` (what we use) | Closest to real production — path routing, single entry point, standard port 80 |
| `LoadBalancer` | Real cloud clusters (EKS/GKE/AKS) — cloud provisions a public IP automatically |

---

### 9. Clean up everything

#### Delete the kind cluster
```bash
kind delete cluster --name banking-cluster
```

#### Remove the Docker image
```bash
docker rmi banking-api:1.0.0
```

#### Remove all stopped containers
```bash
docker container prune -f
```

#### Remove all unused images
```bash
docker image prune -a -f
```

#### Remove all unused volumes
```bash
docker volume prune -f
```

#### Remove all unused networks
```bash
docker network prune -f
```

#### Nuclear option — wipe everything at once
```bash
docker system prune -a --volumes -f
```

> **Warning** — the nuclear option removes all containers, images, volumes, and networks not currently in use, not just the ones from this project.