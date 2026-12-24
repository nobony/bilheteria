# 1. Constrói as telas (HTML, CSS e JavaScript)
FROM registry.access.redhat.com/ubi10/nodejs-24 AS web
WORKDIR /opt/app-root/src/web
COPY --chown=1001:0 web/package.json web/package-lock.json ./
RUN npm ci
COPY --chown=1001:0 web ./
RUN npm run build

# 2. Constrói a API e coloca as telas dentro do .jar
FROM registry.access.redhat.com/ubi10/openjdk-25 AS build
WORKDIR /home/default/app
COPY --chown=185:0 pom.xml ./
RUN mvn -B -ntp dependency:go-offline
COPY --chown=185:0 src src
COPY --from=web --chown=185:0 /opt/app-root/src/web/dist src/main/resources/static
RUN mvn -B -ntp package -DskipTests

# 3. Imagem final: só o Java e o .jar, sem Node, Maven nem código-fonte
FROM registry.access.redhat.com/ubi10/openjdk-25-runtime
COPY --from=build /home/default/app/target/bilheteria-0.0.1-SNAPSHOT.jar /deployments/app.jar
USER 185
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/deployments/app.jar"]
