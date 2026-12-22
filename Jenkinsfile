pipeline {

    agent any

    options {
        timestamps()
        disableConcurrentBuilds()
        timeout(time: 45, unit: 'MINUTES')
    }

    parameters {
        choice(
            name: 'ENV',
            choices: ['prod', 'test', 'dev'],
            description: 'Environnement de déploiement'
        )

        // Heap Maven en Mo — baisser à 768 si le serveur plante encore
        string(
            name: 'MAVEN_HEAP_MB',
            defaultValue: '1024',
            description: 'Mémoire max Maven (Mo) pendant docker build. Essayer 768 si OOM.'
        )

        booleanParam(
            name: 'DEPLOY_VPS',
            defaultValue: false,
            description: 'Déployer ce build sur le VPS de production après publication Docker'
        )

        booleanParam(
            name: 'PUSH_DOCKER',
            defaultValue: true,
            description: 'Pousser l\'image Docker sur le registry'
        )
    }

    environment {
        APP_NAME     = 'backend-tontine'
        DOCKER_IMAGE = 'oliverqueen18/backend-tontine'
        DOCKER_TAG   = "${BUILD_NUMBER}"
        MAVEN_OPTS   = "-Xmx${params.MAVEN_HEAP_MB}m -XX:+UseSerialGC -Djava.awt.headless=true"
    }

    stages {

        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Vérifier les paramètres') {
            steps {
                script {
                    if (!(params.MAVEN_HEAP_MB ==~ /[0-9]+/)) {
                        error('Mémoire invalide')
                    }
                    if (params.DEPLOY_VPS) {
                        if (!params.PUSH_DOCKER || params.ENV != 'prod') {
                            error('Déploiement réservé à ENV=prod avec PUSH_DOCKER activé')
                        }
                        sh 'test "$(git rev-parse HEAD)" = "$(git rev-parse refs/remotes/origin/main)"'
                    }
                }
            }
        }

        // Un seul build Maven, dans Docker (évite mvn host + mvn image = double RAM)
        stage('Docker Build') {
            steps {
                sh """
                set -e
                echo "Build backend plafonné : Maven heap=${params.MAVEN_HEAP_MB} Mo"
                docker build \
                  --build-arg MAVEN_OPTS="${MAVEN_OPTS}" \
                  -t ${DOCKER_IMAGE}:${DOCKER_TAG} \
                  -t ${DOCKER_IMAGE}:latest \
                  -t ${DOCKER_IMAGE}:${params.ENV} \
                  .
                """
            }
        }

        stage('Docker Push') {
            when {
                expression { params.PUSH_DOCKER }
            }
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'dockerhub-credentials',
                    usernameVariable: 'DOCKER_USER',
                    passwordVariable: 'DOCKER_PASS'
                )]) {
                    sh """
                    echo "\$DOCKER_PASS" | docker login -u "\$DOCKER_USER" --password-stdin
                    docker push ${DOCKER_IMAGE}:${DOCKER_TAG}
                    docker push ${DOCKER_IMAGE}:latest
                    docker push ${DOCKER_IMAGE}:${params.ENV}
                    """
                }
            }
        }

        stage('Deploy to VPS') {
            when { expression { params.DEPLOY_VPS } }
            steps {
                withCredentials([
                    sshUserPrivateKey(credentialsId: 'ssh-server-credentials',
                        keyFileVariable: 'VPS_KEY', usernameVariable: 'VPS_USER'),
                    string(credentialsId: 'tontine-db-password', variable: 'TONTINE_DB_PASS'),
                    string(credentialsId: 'tontine-jwt-secret', variable: 'TONTINE_JWT_SECRET')
                ]) {
                    sh 'bash ci/send-deploy.sh'
                }
            }
        }
    }

    post {
        success {
            echo "Pipeline TONTINE backend reussi (${DOCKER_IMAGE}:${DOCKER_TAG})"
        }
        failure {
            echo 'Échec du pipeline. Vérifier les journaux de la dernière étape.'
        }
        always {
            sh '''
            docker image prune -f || true
            docker builder prune -f --filter until=24h || true
            '''
            cleanWs()
        }
    }
}
