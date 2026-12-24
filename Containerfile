FROM registry.access.redhat.com/ubi10/openjdk-25 AS build
WORKDIR /home/default/app
COPY --chown=185:0 pom.xml ./
COPY --chown=185:0 src src
RUN mvn -B -ntp package -DskipTests

FROM registry.access.redhat.com/ubi10/openjdk-25-runtime
COPY --from=build /home/default/app/target/bilheteria-0.0.1-SNAPSHOT.jar /deployments/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/deployments/app.jar"]