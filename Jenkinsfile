Set-Location "$env:USERPROFILE\Desktop\SoukPlace\soukplace"
if ((git branch --show-current) -ne 'feature/ci-jenkins') {
    throw "Place-toi sur feature/ci-jenkins avant de modifier Jenkinsfile."
}

@'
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

        stage('Archiver le JAR') {
            steps {
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }
    }
}
'@ | Set-Content -Encoding Ascii -LiteralPath .\Jenkinsfile

git diff -- Jenkinsfile   }
        }
    }
}