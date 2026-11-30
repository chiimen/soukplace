pipeline {
    agent any

    tools {
        jdk 'JDK17'
        maven 'M2_HOME'
    }

    options {
        timestamps()
        disableConcurrentBuilds()
    }

    stages {
        stage('Tests unitaires') {
            steps {
                script {
                    if (isUnix()) {
                        sh 'mvn -B -ntp clean test'
                    } else {
                        bat 'mvn -B -ntp clean test'
                    }
                }
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/TEST-*.xml',
                          allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/surefire-reports/TEST-*.xml',
                                     allowEmptyArchive: true
                }
            }
        }

        stage('Tests d integration PostgreSQL') {
            steps {
                script {
                    if (isUnix()) {
                        sh 'mvn -B -ntp verify -DskipUnitTests=true'
                    } else {
                        bat 'mvn -B -ntp verify -DskipUnitTests=true'
                    }
                }
            }
            post {
                always {
                    junit testResults: 'target/failsafe-reports/TEST-*.xml',
                          allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/failsafe-reports/TEST-*.xml,target/site/jacoco/**',
                                     allowEmptyArchive: true
                }
            }
        }

        stage('SonarQube et Quality Gate') {
            steps {
                withCredentials([
                    string(credentialsId: 'sonarqube-soukplace-token', variable: 'SONAR_TOKEN')
                ]) {
                    sh '''
                        set +x
                        set -eu

                        if [ ! -s target/site/jacoco/jacoco.xml ]; then
                            echo "Rapport JaCoCo XML introuvable."
                            exit 1
                        fi

                        mvn -B -ntp org.sonarsource.scanner.maven:sonar-maven-plugin:3.11.0.3922:sonar \\
                            -Dsonar.host.url=http://127.0.0.1:9000 \\
                            -Dsonar.projectKey=soukplace \\
                            -Dsonar.login="$SONAR_TOKEN" \\
                            -Dsonar.coverage.jacoco.xmlReportPaths=target/site/jacoco/jacoco.xml \\
                            -Dsonar.qualitygate.wait=true \\
                            -Dsonar.qualitygate.timeout=180
                    '''
                }
            }
        }

        stage('Publier dans Nexus') {
            steps {
                withCredentials([
                    usernamePassword(
                        credentialsId: 'nexus-soukplace-publish',
                        usernameVariable: 'NEXUS_USER',
                        passwordVariable: 'NEXUS_PASSWORD'
                    )
                ]) {
                    sh '''
                        set +x
                        set -eu

                        set -- target/soukplace-*.jar
                        if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then
                            echo "Un seul JAR SoukPlace est attendu dans target/."
                            exit 1
                        fi
                        jar_file="$1"

                        case "$jar_file" in
                            *-SNAPSHOT.jar) repository=maven-snapshots ;;
                            *) repository=maven-releases ;;
                        esac

                        settings=$(mktemp)
                        trap 'rm -f "$settings"' 0
                        cat > "$settings" <<'EOF'
<settings>
    <servers>
        <server>
            <id>nexus-soukplace</id>
            <username>${env.NEXUS_USER}</username>
            <password>${env.NEXUS_PASSWORD}</password>
        </server>
    </servers>
</settings>
EOF

                        mvn -B -ntp -s "$settings" \\
                            org.apache.maven.plugins:maven-deploy-plugin:3.1.4:deploy-file \\
                            -DrepositoryId=nexus-soukplace \\
                            -Durl="http://127.0.0.1:8081/repository/$repository/" \\
                            -Dfile="$jar_file" \\
                            -DpomFile=pom.xml
                    '''
                }
            }
        }

        stage('Archiver le JAR') {
            steps {
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }

        stage('Publier l image Docker') {
            steps {
                withCredentials([
                    usernamePassword(
                        credentialsId: 'dockerhub-soukplace-push',
                        usernameVariable: 'DOCKERHUB_USER',
                        passwordVariable: 'DOCKERHUB_TOKEN'
                    )
                ]) {
                    sh '''
                        set +x
                        set -eu

                        set -- target/soukplace-*.jar
                        if [ "$#" -ne 1 ] || [ ! -f "$1" ]; then
                            echo "Un seul JAR SoukPlace est attendu dans target/."
                            exit 1
                        fi

                        jar_name=${1##*/}
                        version=${jar_name#soukplace-}
                        version=${version%.jar}
                        commit=$(git rev-parse HEAD)
                        short_commit=$(git rev-parse --short=12 HEAD)
                        repo="$DOCKERHUB_USER/soukplace"
                        image="$repo:$version-$short_commit"

                        DOCKER_CONFIG=$(mktemp -d)
                        export DOCKER_CONFIG
                        trap 'rm -rf "$DOCKER_CONFIG"' 0

                        printf '%s' "$DOCKERHUB_TOKEN" |
                            docker login --username "$DOCKERHUB_USER" --password-stdin

                        docker build --label "org.opencontainers.image.revision=$commit" --tag "$image" .

                        if ! docker push "$image" > target/docker-push.log 2>&1; then
                            cat target/docker-push.log
                            exit 1
                        fi
                        cat target/docker-push.log

                        digest=$(awk '/digest: sha256:/ {
                            for (i = 1; i < NF; i++) {
                                if ($i == "digest:") { print $(i + 1) }
                            }
                        }' target/docker-push.log | tail -n 1)

                        if ! printf '%s\\n' "$digest" | grep -Eq '^sha256:[0-9a-f]{64}$'; then
                            echo "Digest de publication Docker introuvable."
                            exit 1
                        fi

                        printf 'Commit: %s\\nTag: %s\\nImage Minikube: %s@%s\\n' \\
                            "$commit" "$image" "$repo" "$digest" | tee target/image-reference.txt
                    '''
                }
                archiveArtifacts artifacts: 'target/image-reference.txt'
            }
        }

        stage('Déployer sur Minikube') {
            steps {
                withCredentials([
                    usernamePassword(
                        credentialsId: 'dockerhub-soukplace-push',
                        usernameVariable: 'DOCKERHUB_USER',
                        passwordVariable: 'DOCKERHUB_TOKEN'
                    )
                ]) {
                    sh '''
                        set +x
                        set -eu

                        k() {
                            /usr/local/bin/kubectl --kubeconfig="$HOME/.kube/config" --context=soukplace-ci "$@"
                        }

                        image=$(sed -n 's/^Image Minikube: //p' target/image-reference.txt)
                        repo=${image%@*}
                        digest=${image##*@}
                        [ "$image" = "$DOCKERHUB_USER/soukplace@$digest" ]
                        printf '%s\\n' "$digest" | grep -Eq '^sha256:[a-f0-9]{64}$'

                        k -n soukplace get secret soukplace-secret >/dev/null

                        umask 077
                        registry_config=$(mktemp)
                        overlay=$(mktemp -d .soukplace-deploy.XXXXXX)
                        trap 'rm -f "$registry_config"; rm -rf "$overlay"' 0

                        python3 - "$registry_config" <<'PY'
import base64
import json
import os
import sys

credentials = os.environ["DOCKERHUB_USER"] + ":" + os.environ["DOCKERHUB_TOKEN"]
auth = base64.b64encode(credentials.encode()).decode()
with open(sys.argv[1], "w", encoding="utf-8") as config:
    json.dump({"auths": {"https://index.docker.io/v1/": {"auth": auth}}}, config)
PY
                        k -n soukplace create secret generic soukplace-registry \\
                            --type=kubernetes.io/dockerconfigjson \\
                            --from-file=".dockerconfigjson=$registry_config" \\
                            --dry-run=client -o yaml > "$registry_config.yaml"
                        k apply -f "$registry_config.yaml"
                        rm -f "$registry_config.yaml"

                        cat > "$overlay/kustomization.yaml" <<EOF
apiVersion: kustomize.config.k8s.io/v1beta1
kind: Kustomization
resources:
  - ../k8s
images:
  - name: imenchi/soukplace
    newName: $repo
    digest: $digest
patches:
  - target:
      kind: Deployment
      name: soukplace
      namespace: soukplace
    patch: |
      - op: add
        path: /spec/template/spec/imagePullSecrets
        value:
          - name: soukplace-registry
EOF
                        k apply -k "$overlay"
                        k -n soukplace rollout status deployment/soukplace --timeout=360s
                        deployed=$(k -n soukplace get deployment soukplace -o jsonpath='{.spec.template.spec.containers[?(@.name=="soukplace")].image}')
                        [ "$deployed" = "$image" ]
                        printf 'Image déployée : %s\\n' "$deployed"
                    '''
                }
            }
        }

        stage('Smoke tests Kubernetes') {
            steps {
                sh '''
                    set -eu

                    /usr/local/bin/kubectl --kubeconfig="$HOME/.kube/config" --context=soukplace-ci \\
                        -n soukplace port-forward --address=127.0.0.1 service/soukplace :8080 > target/app-port-forward.log 2>&1 &
                    tunnel=$!
                    trap 'kill "$tunnel" 2>/dev/null || true' 0

                    port=
                    for attempt in $(seq 1 30); do
                        port=$(sed -n 's/^Forwarding from 127\\.0\\.0\\.1:\\([0-9]*\\) .*/\\1/p' target/app-port-forward.log | head -n 1)
                        [ -z "$port" ] || break
                        kill -0 "$tunnel" 2>/dev/null || break
                        sleep 1
                    done
                    if [ -z "$port" ]; then
                        cat target/app-port-forward.log
                        exit 1
                    fi

                    curl -fsS --max-time 10 "http://127.0.0.1:$port/actuator/health" > target/k8s-health.json
                    curl -fsS --max-time 10 "http://127.0.0.1:$port/api/stands" > target/k8s-stands.json
                    python3 - <<'PY'
import json

with open("target/k8s-health.json", encoding="utf-8") as report:
    if json.load(report).get("status") != "UP":
        raise SystemExit("SoukPlace ne signale pas UP.")

with open("target/k8s-stands.json", encoding="utf-8") as report:
    stands = json.load(report)
    if not isinstance(stands, list) or len(stands) != 12:
        raise SystemExit("L’API doit renvoyer exactement 12 stands.")

print("Health UP · API Stands 12/12")
PY
                '''
                archiveArtifacts artifacts: 'target/k8s-health.json,target/k8s-stands.json'
            }
        }

        stage('Vérifier Prometheus') {
            steps {
                sh '''
                    set -eu

                    k() {
                        /usr/local/bin/kubectl --kubeconfig="$HOME/.kube/config" --context=soukplace-ci "$@"
                    }

                    k create namespace monitoring --dry-run=client -o yaml > target/monitoring-namespace.yaml
                    k apply -f target/monitoring-namespace.yaml
                    k apply -f k8s/monitoring/prometheus-configmap.yaml \\
                        -f k8s/monitoring/prometheus-deployment.yaml \\
                        -f k8s/monitoring/prometheus-service.yaml
                    k -n monitoring rollout status deployment/prometheus --timeout=180s

                    k -n monitoring port-forward --address=127.0.0.1 service/prometheus :9090 > target/prometheus-port-forward.log 2>&1 &
                    tunnel=$!
                    trap 'kill "$tunnel" 2>/dev/null || true' 0

                    port=
                    for attempt in $(seq 1 30); do
                        port=$(sed -n 's/^Forwarding from 127\\.0\\.0\\.1:\\([0-9]*\\) .*/\\1/p' target/prometheus-port-forward.log | head -n 1)
                        [ -z "$port" ] || break
                        kill -0 "$tunnel" 2>/dev/null || break
                        sleep 1
                    done
                    if [ -z "$port" ]; then
                        cat target/prometheus-port-forward.log
                        exit 1
                    fi

                    for attempt in $(seq 1 12); do
                        if curl -fsSG --max-time 5 "http://127.0.0.1:$port/api/v1/query" \\
                            --data-urlencode 'query=up{job="soukplace",instance="soukplace.soukplace.svc.cluster.local:8080"}' \\
                            > target/prometheus-soukplace.json &&
                            python3 -c 'import json, sys; d = json.load(sys.stdin); r = d.get("data", {}).get("result", []); sys.exit(0 if d.get("status") == "success" and len(r) == 1 and r[0]["value"][1] == "1" else 1)' \\
                            < target/prometheus-soukplace.json; then
                            echo 'Prometheus collecte les métriques SoukPlace : up = 1.'
                            exit 0
                        fi
                        sleep 5
                    done

                    echo 'Prometheus ne collecte pas les métriques SoukPlace.'
                    curl -fsS --max-time 5 "http://127.0.0.1:$port/api/v1/targets?state=active" \\
                        > target/prometheus-targets.json || true
                    exit 1
                '''
            }
            post {
                always {
                    archiveArtifacts artifacts: 'target/prometheus-soukplace.json,target/prometheus-targets.json',
                                     allowEmptyArchive: true
                }
            }
        }
    }
}
