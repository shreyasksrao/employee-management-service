.PHONY: test build run clean

test:
	mvn test

build:
	mvn package -DskipTests

run:
	mvn spring-boot:run

clean:
	mvn clean
