# Склад: тестовое приложение (Java + FastAPI + Firebase)

Архитектура:

    Android (Java, Retrofit) ──HTTP + Firebase-токен──> FastAPI ──> SQL (SQLite)
              │                                            │
              └────── Firebase Authentication <────────────┘ (сервер проверяет токен)

Firebase здесь отвечает за авторизацию. Данные о товарах хранятся в SQL-базе на сервере.

## 1. Firebase
1. https://console.firebase.google.com → создать проект.
2. Добавить Android-приложение, package name: `com.example.warehouse`.
3. Скачать `google-services.json` и положить в `android/app/`.
4. Build → Authentication → Sign-in method → включить **Anonymous**.
5. Project settings → Service accounts → Generate new private key → сохранить как `server/serviceAccountKey.json`.

## 2. Сервер
    cd server
    pip install -r requirements.txt
    # режим разработки (без проверки токена):
    uvicorn main:app --host 0.0.0.0 --port 8000
    # с проверкой Firebase-токена:
    FIREBASE_CRED=serviceAccountKey.json uvicorn main:app --host 0.0.0.0 --port 8000   # Windows: set FIREBASE_CRED=...

Документация API откроется на http://localhost:8000/docs

## 3. Android
1. Android Studio → Open → папка `android`.
2. В `ApiClient.java` поправьте `BASE_URL`:
   - эмулятор: `http://10.0.2.2:8000/`
   - реальный телефон: `http://IP_КОМПЬЮТЕРА:8000/` (телефон и компьютер в одной Wi-Fi сети)
3. Run. Нажмите на товар — приход/расход, долгое нажатие — удаление.

## 4. Чтобы работало «через облако»
Firebase не запускает Python-код бесплатно, поэтому FastAPI нужно выложить на отдельный хостинг
(например, Render или Railway; бесплатные условия проверьте на их сайтах). После этого:
- в `ApiClient.BASE_URL` укажите https-адрес сервера;
- загрузите `serviceAccountKey.json` как секретный файл/переменную окружения, `FIREBASE_CRED` — путь к нему;
- на таких хостингах файл SQLite может стираться при перезапуске, поэтому задайте `DATABASE_URL` на
  бесплатный PostgreSQL (например, от Supabase или Neon) и добавьте `psycopg2-binary` в requirements.txt.
