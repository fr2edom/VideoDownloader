# История изменений

## 1.0.0

Первый публичный релиз на основе v0.18-r8.

### Основные возможности

- Поддержка VK Видео, RUTUBE и OK.RU.
- Обновлённый интерфейс приложения.
- Фоновые загрузки и постоянная очередь.
- Индивидуальное управление загрузками.
- Быстрые действия Android.
- Выбор папки сохранения.
- Автоматическая очистка осиротевших файлов.
- Автовозобновление при запуске.
- Приоритет поиска над скачиванием.
- Восстановление отсутствующей папки.
- Проверка доступности скачанных файлов.
- Повторное скачивание без дублирования истории.
- Постоянные идентификаторы UUID v4.
- Отправка скачанных видео.
- Сообщения об ошибках через GitHub.
- Раздел лицензий.
- Автоматическое отображение версии.

---

## История разработки

# Video Downloader 0.1
Прототип Android для ARM64, Android 10+. Java, Chaquopy, yt-dlp.
Откройте каталог в Android Studio с JDK 17, установите Android SDK 35 и Python 3.10/3.11 на компьютере сборки, выполните Gradle Sync, затем Build APK. Если потребуется, задайте путь к Python в конфигурации Chaquopy. Интернет нужен для зависимостей. Gradle wrapper не включён: используйте Gradle 8.9 или создайте wrapper этой версии.
Ограничения: только общедоступные HTTPS-ссылки и готовые MP4 со звуком; FFmpeg, DRM, авторизация, фоновые загрузки, история и отмена не реализованы. Не закрывайте приложение во время загрузки. Нужен запас места примерно вдвое больше размера видео. Сборка и работа с реальными сервисами не проверены. Используйте только видео, на скачивание которых есть разрешение.


## v0.4 experimental
Native Android MediaMuxer for compatible separate MP4 video and AAC audio. FFmpeg not included. Cancellation is cooperative; network calls may take time. Build and device tests pending.

## 0.5
Network extraction retries (3 attempts), 30-second socket timeout, runtime versions, duration and video player chooser. OK clips support remains unverified.


## v0.6
Прямые MP4 OK.ru с неизвестными кодеками допускаются к скачиванию. Перед сохранением проверяется наличие аудио- и видеодорожек через MediaExtractor. HLS с неизвестными кодеками и клипы OK.ru пока не поддерживаются.

## v0.7
Partial files persist in app-private storage. Retry the same URL and format to resume when supported. Clear partial downloads using the new button. CDN diagnostics identify the initially selected format host, not necessarily a redirect target.

## 0.8
- OK.ru: canonical video URL and videoembed fallback.
- Reset formats when URL changes.
- Reuse extracted metadata within a download.
- Display dimensions when available; extended network retry detection.
- Resume key uses normalized URL (old embed partials may need original 0.7).

## 0.9
- OK Clips: resolve canonical clip URL or owner_id/clip_id query to matching movieId from public HTML. Ambiguous IDs rejected.
- Remove repeated MP4 filename suffix.
- Background service not changed. Other short-link formats not verified.


## 0.9.1
VK: прямые HTTPS/HTTP MP4 urlNNN с неизвестными кодеками допускаются к скачиванию; существующая проверка обеих дорожек перед публикацией сохранена. Фоновая загрузка не изменена. Проверена логика фильтрации на синтетических данных; APK и реальные устройства требуют тестирования.

## 0.10
Experimental foreground dataSync service, notification and bounded partial wake lock. Download worker remains in Activity; process death requires manual resume.

## 0.11
Download worker owned by foreground service; Activity restores live state. After completion or cancellation, search again to select quality and resume. Process death requires manual restart.

## 0.12
Android ACTION_SEND (text/plain): extract supported HTTPS link and search formats automatically. Active downloads are not replaced; share again after completion.

## 0.13
Sequential persistent queue; manual resume after process death or failure.


## v0.13.1
Единая задача Android: singleTask, documentLaunchMode=never. Повторные ссылки обрабатываются существующим onNewIntent. Очередь и служба не изменены. Требуется проверка на устройстве.

## 0.14
Full-screen live queue manager, reorder/remove waiting jobs, pause and manual resume/retry. Queue remains in SharedPreferences.

## 0.14.1
Adaptive launcher icon, Android 13 monochrome layer, download notification icon; up to five retries after initial extraction failure. Device/build testing pending.

## 0.15
Main download list, completed history, search and queue controls. History starts with new downloads.

## 0.16
Four equal icon navigation cells, active section tint, green active download fill. Device testing pending.

## 0.17
Separate settings, unified controls, simplified quality selection.

## 0.18
Chaquopy 17.2.0, bundled license notices, user-reviewed GitHub issue drafts, sharing completed files and remaining-time label. License inventory remains preliminary; device tests pending.
