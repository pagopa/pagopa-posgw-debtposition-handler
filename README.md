# pagopa-posgw-debtposition-handler

PagoPA microservice that handles debt positions' lifecycle for pos-gateway domain

[![Quality Gate Status](https://sonarcloud.io/api/project_badges/measure?project=pagopa_pagopa-posgw-debtposition-handler&metric=alert_status)](https://sonarcloud.io/summary/new_code?id=pagopa_pagopa-posgw-debtposition-handler)
[![Coverage](https://sonarcloud.io/api/project_badges/measure?project=pagopa_pagopa-posgw-debtposition-handler&metric=coverage)](https://sonarcloud.io/summary/new_code?id=pagopa_pagopa-posgw-debtposition-handler)


---

## Api Documentation 📖

See
the [OpenAPI 3 here.](https://editor.swagger.io/?url=https://raw.githubusercontent.com/pagopa/pagopa-posgw-debtposition-handler/main/api-spec/debtposition-handler-api.yaml)

---

## Technology Stack

- Kotlin
- Spring Boot

---

## Start Project Locally 🚀

### Prerequisites

- Docker
- GitHub personal access token with `packages:read` permission

### GitHub Token Setup

To access the `pagopa-posgw-common` library from GitHub Packages, you need to set up authentication:

1. Create a GitHub personal access token with `packages:read` permission
2. Set the token as an environment variable:

```shell
export GITHUB_TOKEN=your_github_token_with_packages_read_permission
```

### Populate the environment

The microservice needs a valid `.env` file in order to be run.

If you want to start the application without too much hassle, you can just copy `.env.example` to get a good default
configuration with:

```shell
cp .env.example .env
```

If you want to customize the application environment, expand this table:

<details>
<summary> GPD environment variables </summary>

| Variable name              | Description                                                                                               | Type             | default                 |
|----------------------------|-----------------------------------------------------------------------------------------------------------|------------------|-------------------------|
| `GPD_URI`                  | Base URL of the GPD service.                                                                              | URL              | `http://localhost:3002` |
| `GPD_TIMEOUT`              | Maximum response timeout for GPD requests, in milliseconds.                                               | Positive integer | `1000`                  |
| `GPD_CONNECTION_TIMEOUT`   | Maximum time to establish a connection to GPD, in milliseconds.                                           | Positive integer | `1000`                  |
| `GPD_API_KEY`              | Subscription key sent in the `Ocp-Apim-Subscription-Key` header; use a valid environment-specific secret. | String (secret)  | `primary-key`           |
| `REDIS_HOST`               | Hostname of the Redis server.                                                                             | String           | `localhost`             |
| `REDIS_PORT`               | Port of the Redis server.                                                                                 | Positive integer | `6379`                  |
| `REDIS_PASSWORD`           | Password for the Redis server.                                                                            | String (secret)  | `password`              |
| `REDIS_TIMEOUT`            | Timeout for the Redis server, in milliseconds.                                                            | String           | `2000ms`                |
| `REDIS_CONNECTION_TIMEOUT` | Maximum time to establish a connection to Redis, in milliseconds.                                         | String           | `2000ms`                |
| `REDIS_SSL_ENABLED`        | Whether to use SSL for the Redis connection.                                                              | String           | `true`                  |

These are example values from `.env.example`, not application defaults. The application requires all four variables to
be set.

</details>

### Build Docker Image

```sh
export GITHUB_TOKEN=your_github_token_with_packages_read_permission
docker build --secret id=GITHUB_TOKEN,env=GITHUB_TOKEN -t pagopa-posgw-debtposition-handler .
```

### Run with Docker Compose

Check that the .env file exists and is populated with the correct values (
see [Populate the environment](#populate-the-environment)).

Then start [posgw-local](https://github.com/pagopa/pagopa-posgw-local) project with:

```sh
docker compose up --scale pagopa-posgw-debtposition-handler=0
```

This way you can use the locally build service version with posgw local project, otherwise see posgw local project
README to start all services using docker builds

---

## Develop Locally 💻

### Prerequisites

- Git
- Gradle
- JDK 25

### Run the project

```shell
$ (set -a; source .env.local; set +a && ./gradlew bootRun)
```

### Code formatting

Code formatting checks are automatically performed during build phase.
If the code is not well formatted an error is raised blocking the gradle build.

Helpful commands:

```sh
$ ./gradlew spotlessCheck # --> used to perform format checks
$ ./gradlew spotlessApply # --> used to format all misformatted files
```

### Testing 🧪

#### Unit testing

To run the **Junit** tests:

```shell
$ ./gradlew test
```

#### Integration testing

The [Postman](https://www.postman.com/) collection `api-tests/code-review/debtposition-handler-local-with-iuv.tests.json` calls the services defined in the posgw-local repo.
The code review pipeline runs it with [newman](https://github.com/postmanlabs/newman) in the `IntegrationTest` stage after each push on the branch.

To run it locally:

```shell
newman run api-tests/code-review/<chosen-test>.tests.json \
   --environment=api-tests/code-review/<chosen-test>.env.json \
   --reporters cli,junit \
   --reporter-junit-export Results/<chosen-test>-TEST.xml
```

#### API testing

The [Postman](https://www.postman.com/) collection `api-tests/deploy/debtposition-handler-dev.tests.json` calls the service
through APIM. The deploy pipeline runs it with [newman](https://github.com/postmanlabs/newman) in the `API_DEV_test`
stage after each DEV deploy, with the APIM subscription key injected from the `DEBTPOSITION_HANDLER_API_KEY_DEV`
pipeline secret.

To run it manually against DEV:

```shell
npx newman run api-tests/deploy/debtposition-handler-dev.tests.json \
  -e api-tests/deploy/debtposition-handler-dev.env.json \
  --env-var API_SUBSCRIPTION_KEY=<APIM subscription key>
```

The subscription key is stored in the `debtposition-handler-apim-subscription-key` secret of the posgw Key Vault.
Each successful run creates two real debt positions on GPD UAT, called by the DEV service (with and without a provided IUV) and then invalidates them.

### Pos-gateway Common Library

The service uses the `posgw-common` library which is distributed via GitHub Packages. The library version is configured
in `build.gradle.kts`.

This two properties maps `posgw-common` version and git ref:

````
val posgwCommonVersion = "x.y.z" -> valued with posgw common wanted version
````

The library is automatically downloaded from GitHub Packages during the build process using the configured GitHub token.

---

### Dependency management 🔧

For support reproducible build this project has the following gradle feature enabled:

- [dependency lock](https://docs.gradle.org/9.5.1/userguide/dependency_locking.html)
- [dependency verification](https://docs.gradle.org/9.5.1/userguide/dependency_verification.html)

#### Dependency lock

This feature use the content of `gradle.lockfile` to check the declared dependencies against the locked one.

If a transitive dependencies have been upgraded the build will fail because of the locked version mismatch.

The following command can be used to upgrade dependency lockfile:

```shell
./gradlew dependencies --write-locks 
```

Running the above command will cause the `gradle.lockfile` to be updated against the current project dependency
configuration

#### Dependency verification

This feature is enabled by adding the gradle `./gradle/verification-metadata.xml` configuration file.

Perform checksum comparison against dependency artifact (jar files, zip, ...) and metadata (pom.xml, gradle module
metadata, ...) used during build
and the ones stored into `verification-metadata.xml` file raising error during build in case of mismatch.

The following command can be used to recalculate dependency checksum:

```shell
./gradlew --write-verification-metadata sha256 clean spotlessApply build 
```

In the above command the `clean`, `spotlessApply` `build` tasks where chosen to be run
in order to discover all transitive dependencies used during build and also the ones used during
spotless apply task used to format source code.

The above command will upgrade the `verification-metadata.xml` adding all the newly discovered dependencies' checksum.
Those checksum should be checked against a trusted source to check for corrispondence with the library author published
checksum.

`/gradlew --write-verification-metadata sha256` command appends all new dependencies to the verification files but does
not remove
entries for unused dependencies.

This can make this file grow every time a dependency is upgraded.

To detect and remove old dependencies make the following steps:

1. Delete, if present, the `gradle/verification-metadata.dryrun.xml`
2. Run the gradle write-verification-metadata in dry-mode (this will generate a verification-metadata-dryrun.xml file
   leaving untouched the original verification file)
3. Compare the verification-metadata file and the verification-metadata.dryrun one checking for differences and removing
   old unused dependencies

The 1-2 steps can be performed with the following commands

```Shell
rm -f ./gradle/verification-metadata.dryrun.xml 
./gradlew --write-verification-metadata sha256 clean spotlessApply build --dry-run
```

The resulting `verification-metadata.xml` modifications must be reviewed carefully checking the generated
dependencies checksum against official websites or other secure sources.

If a dependency is not discovered during the above command execution it will lead to build errors.

You can add those dependencies manually by modifying the `verification-metadata.xml`
file adding the following component:

```xml

<verification-metadata>
    <!-- other configurations... -->
    <components>
        <!-- other components -->
        <component group="GROUP_ID" name="ARTIFACT_ID" version="VERSION">
            <artifact name="artifact-full-name.jar">
                <sha256 value="sha value"
                        origin="Description of the source of the checksum value"/>
            </artifact>
            <artifact name="artifact-pom-file.pom">
                <sha256 value="sha value"
                        origin="Description of the source of the checksum value"/>
            </artifact>
        </component>
    </components>
</verification-metadata>
```

Add those components at the end of the components list and then run the

```shell
./gradlew --write-verification-metadata sha256 clean spotlessApply build 
```

that will reorder the file with the added dependencies checksum in the expected order.

Finally, you can add new dependencies both to gradle.lockfile writing verification metadata running

```shell
 ./gradlew dependencies --write-locks --write-verification-metadata sha256
```

For more information read the
following [article](https://docs.gradle.org/9.5.1/userguide/dependency_verification.html#sec:checksum-verification)

## Contributors 👥

Made with ❤️ by PagoPA S.p.A.

### Maintainers

See `CODEOWNERS` file