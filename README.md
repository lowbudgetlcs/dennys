<a id="readme-top"></a>

[![Contributors][contributors-shield]][contributors-url]
[![Forks][forks-shield]][forks-url]
[![Stargazers][stars-shield]][stars-url]
[![Issues][issues-shield]][issues-url]
[![MIT License][license-shield]](LICENSE.txt)

<div align="center">
  <a href="https://github.com/lowbudgetlcs/dennys">
    <img src="https://i.imgur.com/DvZvfNz.png" alt="Denny's logo" width="80" height="80" />
  </a>
  <h1>Denny's</h1>
  <p>The 24/7 Low Budget LCS pancake service!</p>
  <p>
    <a href="#getting-started"><strong>Quick start</strong></a>
    &middot;
    <a href="local-dev/README.md"><strong>Development handbook</strong></a>
    &middot;
    <a href="src/main/resources/openapi/documentation.yaml"><strong>OpenAPI spec</strong></a>
  </p>
  <p>
    <a href="https://github.com/lowbudgetlcs/dennys/issues/new?labels=bug">Report a bug</a>
    &middot;
    <a href="https://github.com/lowbudgetlcs/dennys/issues/new?labels=enhancement">Request a feature</a>
  </p>
</div>

## About the project

This is the main backend service powering all of the Low BudgetLCS's applications. It also makes pancakes!

[![Kotlin][kotlin-shield]](https://kotlinlang.org/)
[![Ktor][ktor-shield]](https://ktor.io/)
[![PostgreSQL][postgres-shield]](https://www.postgresql.org/)
[![Docker][docker-shield]](https://www.docker.com/)

## Getting started

From the repository root, this starts PostgreSQL and launches Dennys:

```sh
./local-dev/setup.sh
./local-dev/do-dennys.sh
```

Open **[Swagger UI](http://127.0.0.1:9292/)** to explore the API.
[Sign in as the local admin](local-dev/README.md#sign-in) to see sample data.

## Contributing

Browse [open issues][issues-url] or suggest a change. For a new endpoint,
start with the [OpenAPI spec](src/main/resources/openapi/documentation.yaml).
The [development handbook](local-dev/README.md) covers debugging, migrations,
tests and builds.

### Contributors

<a href="https://github.com/lowbudgetlcs/dennys/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=lowbudgetlcs/dennys" alt="Low Budget LCS contributors" />
</a>

## License

Distributed under the [MIT License](LICENSE.txt).

<p align="right"><a href="#readme-top">Back to top</a></p>

[contributors-shield]: https://img.shields.io/github/contributors/lowbudgetlcs/dennys.svg?style=for-the-badge
[contributors-url]: https://github.com/lowbudgetlcs/dennys/graphs/contributors
[forks-shield]: https://img.shields.io/github/forks/lowbudgetlcs/dennys.svg?style=for-the-badge
[forks-url]: https://github.com/lowbudgetlcs/dennys/network/members
[stars-shield]: https://img.shields.io/github/stars/lowbudgetlcs/dennys.svg?style=for-the-badge
[stars-url]: https://github.com/lowbudgetlcs/dennys/stargazers
[issues-shield]: https://img.shields.io/github/issues/lowbudgetlcs/dennys.svg?style=for-the-badge
[issues-url]: https://github.com/lowbudgetlcs/dennys/issues
[license-shield]: https://img.shields.io/github/license/lowbudgetlcs/dennys.svg?style=for-the-badge
[kotlin-shield]: https://img.shields.io/badge/Kotlin-7F52FF?logo=kotlin&logoColor=white
[ktor-shield]: https://img.shields.io/badge/Ktor-087CFA?logo=ktor&logoColor=white
[postgres-shield]: https://img.shields.io/badge/PostgreSQL-316192?logo=postgresql&logoColor=white
[docker-shield]: https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white
