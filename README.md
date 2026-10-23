# Cabinet médical : API REST de prise de rendez-vous

API Spring Boot qui gère les comptes, les créneaux de consultation et les rendez-vous d'un cabinet médical, avec trois rôles (patient, médecin, administrateur) et une authentification JWT.

[![CI](https://github.com/blcoussama/SPRING-BOOT-JWT-REST-API/actions/workflows/ci.yml/badge.svg)](https://github.com/blcoussama/SPRING-BOOT-JWT-REST-API/actions/workflows/ci.yml)

Application mobile qui consomme cette API : [ANDROID-JAVA-RETROFIT](https://github.com/blcoussama/ANDROID-JAVA-RETROFIT) (Android, Java, Retrofit).

## Fonctionnalités

| Rôle | Ce qu'il peut faire |
|---|---|
| **Patient** | S'inscrire, consulter l'annuaire des médecins, voir les heures libres d'un médecin, réserver, voir ses rendez-vous, annuler un rendez-vous à venir |
| **Médecin** | Gérer ses créneaux hebdomadaires, voir ses rendez-vous, confirmer ou annuler (avec raison) |
| **Administrateur** | Créer, modifier et supprimer des patients et des médecins, gérer tous les créneaux et rendez-vous, consulter le tableau de bord (statistiques) |

Règles métier appliquées par l'API :

- un créneau hebdomadaire (ex. lundi 09:00-12:00) est découpé en rendez-vous de 30 minutes (paramétrable) ; on ne peut réserver qu'une heure de cette grille, dans le futur et encore libre ;
- une heure ne peut être prise qu'une fois par médecin et par patient ; une annulation libère l'heure ;
- deux réservations simultanées de la même heure : une seule réussit (index unique partiel PostgreSQL) ;
- un rendez-vous déjà annulé ou passé ne peut plus être annulé ; seul un rendez-vous en attente et futur peut être confirmé ;
- un créneau qui contient des rendez-vous à venir ne peut être ni supprimé ni réduit, et un patient ou un médecin qui a des rendez-vous à venir ne peut pas être supprimé (409 dans les deux cas).

## Stack

Java 21, Spring Boot 3.5 (Web, Security, Data JPA, Validation, Actuator), PostgreSQL 17, Flyway, jjwt 0.13 (HS256), Lombok. Tests : JUnit 5, MockMvc, Testcontainers. Docker et Docker Compose.

## Architecture

```
requête HTTP
  -> JwtAuthenticationFilter   vérifie le jeton, recharge l'utilisateur (existe ? même rôle ? même version de jeton ?)
  -> SecurityConfig            routes publiques / admin, réponses JSON 401 et 403
  -> contrôleur (@PreAuthorize) rôle requis pour chaque route
  -> service                   contrôle de propriétaire et règles métier, à partir de l'utilisateur authentifié
  -> repository (JPA)          PostgreSQL, schéma versionné par Flyway (ddl-auto=validate)
```

```
src/main/java/com/cabinet/medical/
├── config/       SecurityConfig, AdminSeeder (compte admin au démarrage), TimeConfig (horloge du cabinet)
├── security/     JwtService, JwtAuthenticationFilter, AuthenticatedUser, LoginAttemptService, réponses 401/403
├── controller/   Auth, Doctor, TimeSlot, Appointment, User, Dashboard
├── service/      règles métier et contrôle d'accès
├── entity/       User, Patient, Doctor, TimeSlot, Appointment
├── dto/          requêtes validées et réponses
├── exception/    exceptions métier + GlobalExceptionHandler (messages sans détail technique)
└── validation/   politique de mot de passe (@StrongPassword)
src/main/resources/db/migration/V1__schema_initial.sql
```

L'identité vient uniquement du jeton : aucune route n'utilise un identifiant de patient ou de médecin envoyé par le client pour décider d'un accès.

## Routes

| Méthode | Route | Accès | Rôle de la route |
|---|---|---|---|
| POST | `/api/auth/register` | public | Inscription (toujours un compte PATIENT) |
| POST | `/api/auth/login` | public, limité | Connexion, renvoie le jeton JWT |
| GET | `/api/auth/validate` | connecté | Vérifie le jeton |
| GET | `/api/auth/me` | connecté | Profil de l'utilisateur connecté |
| POST | `/api/auth/logout` | connecté | Révoque tous les jetons de l'utilisateur |
| GET | `/api/doctors` | public | Annuaire : nom, prénom, spécialité (ni email ni téléphone) |
| GET | `/api/timeslots/doctor/{doctorId}` | connecté | Créneaux hebdomadaires d'un médecin |
| GET | `/api/timeslots/available?doctorId=&date=` | connecté | Heures encore réservables à une date |
| POST | `/api/timeslots` | médecin (pour lui-même), admin (`doctorId` requis) | Créer un créneau |
| PUT, DELETE | `/api/timeslots/{id}` | médecin propriétaire, admin | Modifier, supprimer un créneau |
| GET | `/api/appointments` | admin | Tous les rendez-vous |
| GET | `/api/appointments/me` | patient, médecin | Mes rendez-vous |
| GET | `/api/appointments/{id}` | patient ou médecin concerné, admin | Détail |
| GET | `/api/appointments/patient/{patientId}` | ce patient, admin | Rendez-vous d'un patient |
| GET | `/api/appointments/doctor/{doctorId}` | ce médecin, admin | Rendez-vous d'un médecin |
| POST | `/api/appointments` | patient | Réserver (`doctorId`, `dateTime`, `reason`) |
| POST | `/api/appointments/{id}/confirm` | médecin concerné, admin | Confirmer |
| POST | `/api/appointments/{id}/cancel` | patient ou médecin concerné, admin | Annuler (`cancellationReason` facultative) ; l'API note qui annule |
| GET | `/api/users?role=` | admin | Comptes, filtrables par rôle |
| GET | `/api/users/{id}` | admin | Détail d'un compte |
| POST | `/api/users/patient`, `/api/users/doctor` | admin | Créer un patient, un médecin |
| PUT, DELETE | `/api/users/{id}` | admin | Modifier, supprimer (jamais un administrateur) |
| GET | `/api/admin/dashboard` | admin | Statistiques |
| GET | `/actuator/health` | public | État de l'application |

Codes d'erreur, toujours au même format JSON (`status`, `error`, `message`, `path`, `errors` pour la validation) : 400 (requête invalide), 401 (jeton absent, invalide, expiré ou révoqué), 403 (rôle ou propriétaire incorrect), 404, 409 (conflit : heure prise, déjà annulé...), 429 (trop de tentatives de connexion, en-tête `Retry-After`).

## Lancement local

### Avec Docker (API + PostgreSQL)

Prérequis : Docker et Docker Compose. Créez un fichier `.env` à côté de `docker-compose.yml` (il est ignoré par git) :

```dotenv
# Valeurs à choisir localement
DB_PASSWORD=
# openssl rand -base64 48
JWT_SECRET=
ADMIN_EMAIL=admin@cabinet.local
# 8 caractères minimum, au moins une lettre et un chiffre
ADMIN_PASSWORD=
```

```bash
docker compose up --build
```

L'API écoute sur `http://localhost:8080` (`API_PORT` pour changer de port). Au premier démarrage, Flyway crée le schéma et `AdminSeeder` crée le compte administrateur `ADMIN_EMAIL` / `ADMIN_PASSWORD` s'il n'existe pas (le mot de passe doit respecter la politique ci-dessous ; un compte déjà présent n'est jamais modifié). Il n'existe pas d'autre moyen de créer un administrateur.

```bash
curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d "{\"email\":\"admin@cabinet.local\",\"password\":\"$ADMIN_PASSWORD\"}"
```

### Sans Docker

Prérequis : Java 21 et une base PostgreSQL. Le profil `dev` (par défaut) vise `jdbc:postgresql://localhost:5432/cabinet_medical` avec l'utilisateur `cabinet`.

```bash
export DB_PASSWORD=... JWT_SECRET="$(openssl rand -base64 48)" ADMIN_EMAIL=... ADMIN_PASSWORD=...
./mvnw spring-boot:run
```

## Variables d'environnement

| Variable | Obligatoire | Rôle |
|---|---|---|
| `JWT_SECRET` | oui | Clé HMAC des jetons, **32 octets minimum** : l'application refuse de démarrer sans elle, si elle est trop courte ou si elle correspond à une clé déjà publiée |
| `DB_PASSWORD` | oui | Mot de passe PostgreSQL |
| `DB_URL`, `DB_USERNAME` | en prod | URL JDBC et utilisateur (valeurs locales par défaut en `dev`, fournies par `docker-compose.yml`) |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | non | Compte administrateur créé au démarrage (les deux ou aucun) |
| `JWT_EXPIRATION` | non | Durée de vie d'un jeton (`1h` par défaut) |
| `SPRING_PROFILES_ACTIVE` | non | `dev` (défaut) ou `prod` (image Docker) |
| `APP_TIMEZONE` | non | Fuseau du cabinet pour les règles « futur / passé » (`Africa/Casablanca`) |
| `APPOINTMENT_DURATION` | non | Durée d'un rendez-vous, pas de la grille (`30m`) |
| `PORT` | non | Port HTTP (`8080`) |
| `SERVER_FORWARD_HEADERS_STRATEGY` | non | `native` derrière un reverse proxy de confiance, pour que la limitation par IP voie l'IP réelle |

## Sécurité

- **Contrôle d'accès** : rôle vérifié par `@PreAuthorize` sur chaque route, propriétaire vérifié dans les services (un patient ne lit, ne réserve et n'annule que pour lui ; un médecin ne gère que ses créneaux et ses rendez-vous). `cancelledBy` est déduit du rôle.
- **JWT** : HS256, clé obligatoire vérifiée au démarrage (plus de clé de repli dans le code), durée de vie 1 h. Le filtre recharge l'utilisateur à chaque requête : un compte supprimé, un rôle modifié ou une version de jeton différente invalide le jeton. La déconnexion et le changement de mot de passe incrémentent cette version (révocation).
- **Connexion** : 5 échecs par email ou 20 par IP sur 15 minutes => 429 ; même message pour un email inconnu et un mauvais mot de passe, avec une vérification BCrypt factice pour un temps de réponse comparable.
- **Mots de passe** : BCrypt, 8 caractères minimum avec au moins une lettre et un chiffre, 72 octets maximum.
- **Erreurs** : aucun détail technique renvoyé (ni trace, ni nom de table ou de contrainte) ; les erreurs imprévues sont journalisées côté serveur.
- **Données exposées** : l'annuaire public ne contient ni email ni téléphone ; le motif de consultation n'est jamais journalisé ; `show-sql` désactivé.
- **Base** : schéma versionné par Flyway, Hibernate en `validate`.
- **Image Docker** : JRE seul, utilisateur non root ; seul `/actuator/health` est exposé.
- **Dépendances** : versions corrigées des dépendances vulnérables (Tomcat, Jackson, pilote PostgreSQL...) ; audit `osv-scanner` et recherche de secrets `gitleaks` en CI.

## Tests

```bash
./mvnw verify
```

Docker doit être démarré : les tests d'intégration lancent un vrai PostgreSQL 17 avec Testcontainers et appliquent les migrations Flyway. 57 tests :

- `AppointmentAccessControlTest` : tests d'attaque IDOR (le patient B reçoit 403 sur le rendez-vous du patient A, `patientId` et `cancelledBy` envoyés par le client ignorés, le médecin B n'accède ni aux rendez-vous ni aux créneaux du médecin A, routes admin interdites) ;
- `AppointmentRulesTest` : heures disponibles, grille, passé, double réservation, réservations simultanées, annulation, confirmation, créneaux protégés, suppression de patient ;
- `AuthIntegrationTest` : inscription, mots de passe faibles, limitation à 429, révocation, jetons forgés, annuaire public, erreurs sans fuite, compte admin du seed ;
- tests unitaires de `JwtService`, `LoginAttemptService` et de la politique de mot de passe.

La CI GitHub Actions lance `./mvnw -B verify`, `osv-scanner` et `gitleaks` (tout l'historique).

## Limites connues

- Les compteurs de tentatives de connexion sont en mémoire : ils valent pour une seule instance de l'API.
- Pas de jeton de rafraîchissement : il faut se reconnecter quand le jeton expire (1 h). La révocation s'applique à toutes les sessions de l'utilisateur à la fois.
- Pas de pagination sur les listes, pas de notification (email, SMS) lors d'une confirmation ou d'une annulation.
- Un seul fuseau horaire et une seule durée de rendez-vous pour tout le cabinet.
- Spring Boot 3.5.16 est la dernière version open source de la ligne 3.5 : deux CVE de `spring-webmvc` 6.2.19 (rendu de fragments en Server-Sent Events, `XsltView`) ne sont corrigées qu'en Spring Framework 7. L'API n'utilise aucune de ces fonctionnalités ; elles sont ignorées dans `osv-scanner.toml` jusqu'au 30/04/2027, en attendant une migration vers Spring Boot 4.
- Aucune version n'est actuellement déployée en ligne.

## Origine du projet

Projet personnel : backend d'une application Android de prise de rendez-vous pour un cabinet médical, développé de fin décembre 2025 à début février 2026.

### Ce que j'ai ajouté / corrigé (octobre 2026)

- Correction des failles d'accès (IDOR) : identité tirée du jeton, contrôles de rôle et de propriétaire sur toutes les routes, tests d'attaque.
- Durcissement JWT (clé obligatoire et vérifiée, révocation, réponses 401/403 JSON), limitation des tentatives de connexion, politique de mot de passe, gestion des erreurs sans fuite.
- Corrections métier : heure annulée de nouveau réservable, heures disponibles réelles, grille de créneaux, annulation contrôlée, suppression de compte contrôlée.
- Flyway, profils `dev`/`prod`, compte administrateur créé au démarrage, Docker et Docker Compose.
- Montée de versions (Spring Boot 3.5.16, jjwt 0.13, correctifs de dépendances), tests d'intégration avec Testcontainers, CI.
- Nettoyage du dépôt : historique purgé des journaux, notes de travail et anciens identifiants (tous révoqués), commentaires allégés, README.
