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
        stage('Build et tests') {
            steps {
                script {
                    if (isUnix()) {
                        sh 'mvn -B -ntp clean verify'
                    } else {
                        bat 'mvn -B -ntp clean verify'
                    }
                }
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/TEST-*.xml',
                          allowEmptyResults: true

                    junit testResults: 'target/failsafe-reports/TEST-*.xml',
                          allowEmptyResults: true

                    archiveArtifacts(
                        artifacts: 'target/surefire-reports/TEST-*.xml,target/failsafe-reports/TEST-*.xml,target/site/jacoco/**',
                        allowEmptyArchive: true
                    )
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
    }
}