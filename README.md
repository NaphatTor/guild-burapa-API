# Guild Burapa API

A Spring Boot REST API for Guild Seed Finder, a web app that helps Burapa guild members track flower seeds and gives admins tools to manage the guild.

## 🚀 Features

- Save each member's flower seed inventory and see who has a seed across the guild
- Track guild league rounds, scores, standings, and donations
- Verify Firebase ID tokens and enforce member and admin permissions
- Manage members and accounts, and review Google sign-up requests

## 🛠️ Built With

- Java 25
- Spring Boot 4.1 and Spring Security
- Firebase Admin SDK, Firebase Authentication, and Cloud Firestore
- Maven and Docker

## 🏃‍♂️ Getting Started

You'll need JDK 25, Maven 3.9.x, Node.js 24.22.1, and npm for local development.

1. Clone the repository.

   ```bash
   git clone https://github.com/NaphatTor/guild-burapa-API.git
   cd guild-burapa-API
   ```

2. Start the Firebase Auth and Firestore emulators from the API directory.

   ```bash
   npx --yes firebase-tools emulators:start --project burapa-ed6dd --only auth,firestore
   ```

3. In a second terminal, open the API directory and start Spring Boot. The commands below use PowerShell.

   ```powershell
   $env:SPRING_PROFILES_ACTIVE = 'local'
   $env:FIREBASE_AUTH_EMULATOR_HOST = '127.0.0.1:9098'
   $env:FIRESTORE_EMULATOR_HOST = '127.0.0.1:8083'
   mvn spring-boot:run
   ```

4. Open the [health endpoint](http://localhost:8082/api/v1/health). It should return `{"status":"UP"}`. The [Emulator UI](http://127.0.0.1:4001) shows the local Auth and Firestore data.

Run `mvn clean verify` for the standard build and tests. See the [emulator test guide](docs/emulator-transactions.md) for integration tests.

See the [Admin API reference](ADMIN_API.md) for endpoint details and the [Guild Burapa UI](https://github.com/NaphatTor/guild-burapa-UI) for the frontend setup.

## 📁 Project Structure

```
guild-burapa-API/
├── src/main/java/      # API controllers, business logic, and Firebase integration
├── src/main/resources/ # Spring configuration for local and live profiles
├── src/test/java/      # API, service, and emulator tests
├── docs/               # Development and deployment guides
├── scripts/            # Test and migration scripts
├── firebase.json       # Local emulator configuration
└── pom.xml             # Maven dependencies and build configuration
```
