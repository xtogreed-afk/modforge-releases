name: build

on:
  push:
  pull_request:
  workflow_dispatch:

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4

      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: {{ci_java}}

      # modforge-cache: состояние проекта между сборками, чтобы неизменённые задачи показывали UP-TO-DATE
      - name: Restore build state
        uses: actions/cache@v4
        with:
          path: |
            .gradle
            build
          key: mf-${{ runner.os }}-${{ hashFiles('**/*.gradle*', '**/gradle.properties') }}-${{ github.sha }}
          restore-keys: |
            mf-${{ runner.os }}-${{ hashFiles('**/*.gradle*', '**/gradle.properties') }}-
            mf-${{ runner.os }}-

      # Старые jar из кэша не нужны: в итоге должна остаться только свежая версия
      - name: Clean old jars
        run: rm -f build/libs/*.jar

      # Версию Gradle определяет gradle-wrapper из официального MDK
      - name: Build
        run: |
          chmod +x gradlew
          ./gradlew build --no-daemon --stacktrace

      - uses: actions/upload-artifact@v4
        with:
          name: {{mod_id}}-jar
          path: build/libs/*.jar
          if-no-files-found: error
