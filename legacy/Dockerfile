# Build the WAR first: mvn -f legacy/pom.xml package
FROM tomcat:9.0-jdk11-temurin
RUN rm -rf /usr/local/tomcat/webapps/*
COPY target/orders-legacy.war /usr/local/tomcat/webapps/ROOT.war
EXPOSE 8080
