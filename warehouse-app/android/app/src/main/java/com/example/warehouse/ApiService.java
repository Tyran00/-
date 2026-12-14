package com.example.warehouse;

import java.util.List;

import retrofit2.Call;
import retrofit2.http.Body;
import retrofit2.http.DELETE;
import retrofit2.http.GET;
import retrofit2.http.POST;
import retrofit2.http.Path;

public interface ApiService {
    @GET("auth/me")
    Call<UserProfile> getMe();

    @GET("products")
    Call<List<Product>> getProducts();

    @POST("products")
    Call<Product> addProduct(@Body ProductCreate product);

    @POST("products/{id}/movements")
    Call<Product> addMovement(@Path("id") int id, @Body MovementRequest movement);

    @DELETE("products/{id}")
    Call<Void> deleteProduct(@Path("id") int id);
}
