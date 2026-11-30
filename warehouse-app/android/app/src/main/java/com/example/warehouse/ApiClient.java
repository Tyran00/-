package com.example.warehouse;

import com.google.android.gms.tasks.Tasks;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GetTokenResult;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ApiClient {

    // Эмулятор: 10.0.2.2 = ваш компьютер. Реальный телефон: IP компьютера в Wi-Fi (например, 192.168.1.10).
    // Если сервер выложен в интернет, укажите его https-адрес.
    private static final String BASE_URL = "http://10.0.2.2:8000/";

    private static ApiService service;

    public static ApiService get() {
        if (service == null) {
            // Перед каждым запросом добавляем Firebase-токен (интерцептор работает в фоновом потоке)
            OkHttpClient client = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        Request.Builder builder = chain.request().newBuilder();
                        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
                        if (user != null) {
                            try {
                                GetTokenResult result = Tasks.await(user.getIdToken(false));
                                builder.header("Authorization", "Bearer " + result.getToken());
                            } catch (Exception ignored) {
                                // без токена сервер вернёт 401
                            }
                        }
                        return chain.proceed(builder.build());
                    })
                    .build();

            service = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                    .create(ApiService.class);
        }
        return service;
    }
}
