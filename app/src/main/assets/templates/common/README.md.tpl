# {{mod_name}}

{{description}}

| | |
|---|---|
| Загрузчик | {{loader_name}} |
| Minecraft | {{mc_version}} |
| Java | {{java_version}} |
| Маппинги | {{mappings_name}} |
| Версия мода | {{mod_version}} |

Проект создан в ModForge.

## Сборка

```
gradle build
```

Готовый `.jar` появится в `build/libs/`.
Если в проекте есть `gradlew` — используйте `./gradlew build`.
Если его нет, выполните один раз `gradle wrapper --gradle-version {{gradle_version}}` или соберите через GitHub Actions
(файл `.github/workflows/build.yml` уже настроен: запушьте проект в репозиторий и скачайте артефакт).

## Структура

- `src/main/java/{{package_path}}/` — код мода, точка входа `{{class_name}}`
- `src/main/resources/assets/{{mod_id}}/` — текстуры, модели, локализация (`lang/`)
- `src/main/resources/data/{{mod_id}}/` — рецепты, таблицы добычи, теги

## Лицензия

{{license}}, © {{year}} {{author}}
