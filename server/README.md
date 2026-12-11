# Сервер Nibby

API для совместного учёта продуктов, покупок и долгов внутри группы.

Стек — Kotlin, Ktor, PostgreSQL 16, Exposed, HikariCP, Flyway и JWT. Тесты используют JUnit и Ktor testApplication.

## Запуск

Нужны Docker с Compose и свободный порт 8080. Выполняйте команды из каталога `server/`.

```sh
cp -n .env.example .env
```

В `.env` задайте `POSTGRES_PASSWORD` для администратора PostgreSQL, `DATABASE_PASSWORD` для приложения и `JWT_SECRET` со случайным секретом длиной от 32 байт.

Для отправки писем восстановления укажите `SMTP_HOST`, `SMTP_FROM`, `SMTP_USER`, `SMTP_PASSWORD` и `PASSWORD_RESET_URL`. Порт `SMTP_PORT` по умолчанию равен 587.

```sh
docker compose up --build
```

API доступен по адресу `http://127.0.0.1:8080/api/v1`.

Для локального запуска необходимо предварительно создать базу данных PostgreSQL и применить SQL-миграции из src/main/resources/db/migration. При интеграционном тестировании миграции применяются автоматически.

## Тесты

Нужны JDK 21 и отдельная база `nibby_test` на PostgreSQL 16. Тестовая роль должна владеть этой базой и иметь атрибуты `LOGIN NOSUPERUSER NOBYPASSRLS`. Выполните из каталога `server/` с учётными данными тестовой роли.

```sh
export TEST_DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/nibby_test
export TEST_DATABASE_USER=nibby_test
export TEST_DATABASE_PASSWORD='пароль тестовой роли'
./gradlew test
```

## Облачное развёртывание

Версия: 0.3.0.
- Хостинг: Render, Frankfurt.
- API: https://nibby-api.onrender.com/api/v1
- PostgreSQL 16, внутренняя сеть Render.
- Docker-образ: smetik/nibby-api:0.3.0.
- Почтовый сервис: Mailjet, SMTP, STARTTLS, порт 2525.
- Миграции: V1–V8.

## Результаты тестирования

- Автоматические тесты: 53/53.
- Newman: 51 запрос, 95/95 проверок.
- Восстановление пароля по почте проверено.
- Повторное использование reset-токена запрещено.
- API проверен после ограничения доступа к БД.

## Ограничения

- Бесплатный сервер засыпает при отсутствии запросов.
- Облачная БД бесплатна до 10.01.2027.
- Письма могут попадать в спам.
