package com.example.warehouse;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;

public class ApiClient {
    private static final String BASE_URL = "https://valiant-fascination-production.up.railway.app/";
    private static ApiService apiService;
    private static String idToken;

    public static void setIdToken(String token) {
        idToken = token;
        apiService = null;
    }

    public static ApiService get() {
        return getApiService();
    }

    public static ApiService getApiService() {
        if (apiService == null) {
            OkHttpClient client = new OkHttpClient.Builder()
                    .addInterceptor(chain -> {
                        Request.Builder builder = chain.request().newBuilder();
                        if (idToken != null && !idToken.isEmpty()) {
                            builder.addHeader("Authorization", "Bearer " + idToken);
                        }
                        return chain.proceed(builder.build());
                    })
                    .build();

            Retrofit retrofit = new Retrofit.Builder()
                    .baseUrl(BASE_URL)
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build();

            apiService = retrofit.create(ApiService.class);
        }
        return apiService;
    }
}
