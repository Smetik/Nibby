# Nibby

**Nibby** — мобильное Android-приложение для совместного учета продуктов и распределения расходов между людьми, проживающими вместе.

## Возможности

- Создание групп и приглашение участников
- Общие и личные покупки с распределением стоимости поровну или по потреблению
- Сканирование штрихкода камерой и ручной ввод. Поиск названия через серверный каталог Open Food Facts
- Учет остатка, история операций, возвраты, прощение долга и выкуп
- Просмотр сохраненных данных без сети. Общие изменения применяются после подтверждения сервером

Android-клиент использует Kotlin, Compose, Hilt, Room, DataStore, Retrofit и CameraX. Сервер на Ktor хранит общие данные и рассчитывает взаиморасчеты в PostgreSQL.

## Дизайн-система

Дизайн-система Nibby разработана в Figma и включает
светлую и темную темы, типографику, сетку отступов
и библиотеку компонентов (кнопки, поля ввода, карточки).

[Открыть дизайн-систему Nibby в Figma](https://www.figma.com/design/hOSmpxTzpOeHdp4crxBSmE/Nibby---Design-System)

## Интерактивный прототип

[Открыть прототип Nibby](https://www.figma.com/proto/hOSmpxTzpOeHdp4crxBSmE/Nibby-%E2%80%94-Design-System?node-id=75-279&t=gTEayNUiIdc1bw1a-1&scaling=min-zoom&content-scaling=fixed&page-id=44%3A38&starting-point-node-id=75%3A279&show-proto-sidebar=1)

[Карта навигации](https://www.figma.com/design/hOSmpxTzpOeHdp4crxBSmE/Nibby-Design-System?node-id=109-38)

## Версия

Android 1.0.0, минимальная версия Android — 8.0 (API 26). Сервер и команды его развертывания описаны отдельно. [Документация сервера](server/README.md)

## Сборка Android

Нужны JDK 21, Android SDK Platform 36 и Build Tools 35.0.0. В Android Studio откройте каталог `android/`. В терминале укажите JDK 21 через `JAVA_HOME`, а путь к SDK через `ANDROID_HOME` или локальный `android/local.properties`.

```bash
cd android
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :domain:test testDebugUnitTest ktlintCheck lintDebug
./gradlew :domain:koverHtmlReport :presentation:koverHtmlReportDebug
```

Для проверки запуска включите эмулятор с API 26 или новее. Добавьте Android SDK Platform Tools в `PATH` для команды `adb`.

```bash
./gradlew :app:installDebug
adb shell am start -n ru.ngknn.nibby/.MainActivity
./gradlew :app:connectedDebugAndroidTest :presentation:connectedDebugAndroidTest :data:connectedDebugAndroidTest
```

## Release APK

Из каталога `android/` запустите `./gradlew :app:assembleRelease`. R8 оптимизирует код и ресурсы. APK появится в `app/build/outputs/apk/release/`, таблица имен R8 — в `app/build/outputs/mapping/release/mapping.txt`.

Правила сохранения Room, Retrofit и Kotlin Serialization поставляются вместе с библиотеками и входят в объединенную конфигурацию R8. Она доступна рядом с таблицей имен в `configuration.txt`.

Для подписанной сборки передайте через защищенное окружение все четыре переменные.

| Переменная | Значение |
|---|---|
| `NIBBY_RELEASE_KEYSTORE` | Абсолютный путь к хранилищу ключей вне репозитория |
| `NIBBY_RELEASE_STORE_PASSWORD` | Пароль хранилища |
| `NIBBY_RELEASE_KEY_ALIAS` | Псевдоним ключа |
| `NIBBY_RELEASE_KEY_PASSWORD` | Пароль ключа |

При отсутствии переменных Gradle собирает `app-release-unsigned.apk`. С настроенным ключом Gradle собирает `app-release.apk`. Подпись проверяется командой `apksigner verify app/build/outputs/apk/release/app-release.apk` из Android Build Tools.

## GitHub Actions

Android CI запускает сборку, тесты JVM и эмулятора, Ktlint, Android Lint и Kover. Результаты доступны в артефакте `android-build-and-reports`. [Android CI](.github/workflows/android.yml)

Release workflow собирает и проверяет подписанный APK при отправке тега вида `v1.0.0`. Настройте окружение `android-release` в GitHub и внесите в его секреты `NIBBY_RELEASE_KEYSTORE_BASE64` с содержимым хранилища в Base64 и три переменные паролей и псевдонима из таблицы. APK и таблица имен R8 сохраняются как артефакт запуска. [Android Release APK](.github/workflows/android-release.yml)

Backend CI запускает тесты Ktor с PostgreSQL и сохраняет результаты в `backend-test-reports`. [Backend CI](.github/workflows/backend.yml)

## Материалы проверки

- [Список изменений](CHANGELOG.md)
- [Тест-план и тест-кейсы](docs/25-app-testing.docx)
- [Скриншоты Android](docs/android-screenshots)
