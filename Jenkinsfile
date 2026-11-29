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

        stage('Archiver le JAR') {
            steps {
                archiveArtifacts artifacts: 'target/*.jar', fingerprint: true
            }
        }
    }
}