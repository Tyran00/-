package com.example.warehouse;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class LoginActivity extends AppCompatActivity {

    public static final String PREFS_NAME = "warehouse_prefs";
    public static final String KEY_ROLE = "user_role";
    public static final String KEY_NAME = "user_name";
    public static final String KEY_EMAIL = "user_email";

    private EditText emailInput;
    private EditText passwordInput;
    private Button loginButton;
    private ProgressBar progressBar;
    private FirebaseAuth auth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        auth = FirebaseAuth.getInstance();
        emailInput = findViewById(R.id.emailInput);
        passwordInput = findViewById(R.id.passwordInput);
        loginButton = findViewById(R.id.loginButton);
        progressBar = findViewById(R.id.progressBar);

        loginButton.setOnClickListener(v -> attemptLogin());

        // Если уже залогинены в Firebase — сразу подтягиваем токен и профиль
        if (auth.getCurrentUser() != null) {
            fetchTokenAndProfile(auth.getCurrentUser());
        }
    }

    private void attemptLogin() {
        String email = emailInput.getText().toString().trim();
        String password = passwordInput.getText().toString();

        if (email.isEmpty() || password.isEmpty()) {
            Toast.makeText(this, "Введите email и пароль", Toast.LENGTH_SHORT).show();
            return;
        }

        setLoading(true);
        auth.signInWithEmailAndPassword(email, password)
                .addOnCompleteListener(this, task -> {
                    if (task.isSuccessful() && auth.getCurrentUser() != null) {
                        fetchTokenAndProfile(auth.getCurrentUser());
                    } else {
                        setLoading(false);
                        String msg = task.getException() != null ? task.getException().getMessage() : "Ошибка входа";
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void fetchTokenAndProfile(FirebaseUser fbUser) {
        setLoading(true);
        fbUser.getIdToken(true).addOnCompleteListener(tokenTask -> {
            if (!tokenTask.isSuccessful() || tokenTask.getResult() == null) {
                setLoading(false);
                Toast.makeText(this, "Не удалось получить токен", Toast.LENGTH_SHORT).show();
                return;
            }

            String token = tokenTask.getResult().getToken();
            ApiClient.setIdToken(token);

            ApiClient.get().getMe().enqueue(new Callback<UserProfile>() {
                @Override
                public void onResponse(Call<UserProfile> call, Response<UserProfile> response) {
                    setLoading(false);
                    if (response.isSuccessful() && response.body() != null) {
                        UserProfile profile = response.body();
                        saveSession(profile);
                        openMain(profile.role);
                    } else {
                        Toast.makeText(LoginActivity.this,
                                "Ошибка получения профиля: " + response.code(),
                                Toast.LENGTH_SHORT).show();
                    }
                }

                @Override
                public void onFailure(Call<UserProfile> call, Throwable t) {
                    setLoading(false);
                    Toast.makeText(LoginActivity.this,
                            "Нет связи с сервером: " + t.getMessage(),
                            Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void saveSession(UserProfile profile) {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
                .putString(KEY_ROLE, profile.role != null ? profile.role : "client")
                .putString(KEY_NAME, profile.full_name != null ? profile.full_name : "")
                .putString(KEY_EMAIL, profile.email != null ? profile.email : "")
                .apply();
    }

    private void openMain(String role) {
        Intent intent = new Intent(this, MainActivity.class);
        intent.putExtra(KEY_ROLE, role);
        startActivity(intent);
        finish();
    }

    private void setLoading(boolean loading) {
        progressBar.setVisibility(loading ? View.VISIBLE : View.GONE);
        loginButton.setEnabled(!loading);
        emailInput.setEnabled(!loading);
        passwordInput.setEnabled(!loading);
    }
}
