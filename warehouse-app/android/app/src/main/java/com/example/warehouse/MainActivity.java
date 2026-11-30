package com.example.warehouse;

import android.os.Bundle;
import android.text.InputType;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.auth.FirebaseAuth;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    private final List<Product> products = new ArrayList<>();
    private ArrayAdapter<Product> adapter;
    private ApiService api;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        api = ApiClient.get();
        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, products);

        ListView listView = findViewById(R.id.listView);
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((parent, view, position, id) -> showMovementDialog(products.get(position)));
        listView.setOnItemLongClickListener((parent, view, position, id) -> {
            confirmDelete(products.get(position));
            return true;
        });

        Button addButton = findViewById(R.id.addButton);
        addButton.setOnClickListener(v -> showAddDialog());

        signInThenLoad();
    }

    /** Анонимный вход в Firebase, чтобы получить токен для сервера. */
    private void signInThenLoad() {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        if (auth.getCurrentUser() != null) {
            loadProducts();
            return;
        }
        auth.signInAnonymously().addOnCompleteListener(task -> {
            if (task.isSuccessful()) {
                loadProducts();
            } else {
                toast("Не удалось войти в Firebase");
            }
        });
    }

    private void loadProducts() {
        api.getProducts().enqueue(new Callback<List<Product>>() {
            @Override
            public void onResponse(Call<List<Product>> call, Response<List<Product>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    products.clear();
                    products.addAll(response.body());
                    adapter.notifyDataSetChanged();
                } else {
                    toast("Ошибка сервера: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<List<Product>> call, Throwable t) {
                toast("Нет связи с сервером: " + t.getMessage());
            }
        });
    }

    /** Диалог добавления нового товара. */
    private void showAddDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 16, 48, 0);

        EditText name = new EditText(this);
        name.setHint("Название");
        EditText barcode = new EditText(this);
        barcode.setHint("Штрихкод (необязательно)");
        EditText qty = new EditText(this);
        qty.setHint("Начальное количество");
        qty.setInputType(InputType.TYPE_CLASS_NUMBER);
        layout.addView(name);
        layout.addView(barcode);
        layout.addView(qty);

        new AlertDialog.Builder(this)
                .setTitle("Новый товар")
                .setView(layout)
                .setPositiveButton("Добавить", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        toast("Введите название");
                        return;
                    }
                    int q = parseInt(qty.getText().toString());
                    ProductCreate body = new ProductCreate(n, barcode.getText().toString().trim(), q);
                    api.addProduct(body).enqueue(reloadCallback());
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    /** Диалог прихода/расхода для выбранного товара. */
    private void showMovementDialog(Product product) {
        EditText qty = new EditText(this);
        qty.setHint("Количество");
        qty.setInputType(InputType.TYPE_CLASS_NUMBER);

        new AlertDialog.Builder(this)
                .setTitle(product.name + " (на складе: " + product.quantity + ")")
                .setView(qty)
                .setPositiveButton("Приход", (d, w) -> sendMovement(product, "in", qty))
                .setNegativeButton("Расход", (d, w) -> sendMovement(product, "out", qty))
                .setNeutralButton("Отмена", null)
                .show();
    }

    private void sendMovement(Product product, String type, EditText qty) {
        int q = parseInt(qty.getText().toString());
        if (q <= 0) {
            toast("Введите количество больше нуля");
            return;
        }
        api.addMovement(product.id, new MovementRequest(type, q)).enqueue(reloadCallback());
    }

    private void confirmDelete(Product product) {
        new AlertDialog.Builder(this)
                .setTitle("Удалить «" + product.name + "»?")
                .setPositiveButton("Удалить", (d, w) -> api.deleteProduct(product.id).enqueue(new Callback<Void>() {
                    @Override
                    public void onResponse(Call<Void> call, Response<Void> response) {
                        loadProducts();
                    }

                    @Override
                    public void onFailure(Call<Void> call, Throwable t) {
                        toast("Нет связи с сервером");
                    }
                }))
                .setNegativeButton("Отмена", null)
                .show();
    }

    /** После успешного изменения перезагружаем список; ошибки показываем тостом. */
    private Callback<Product> reloadCallback() {
        return new Callback<Product>() {
            @Override
            public void onResponse(Call<Product> call, Response<Product> response) {
                if (response.isSuccessful()) {
                    loadProducts();
                } else if (response.code() == 400) {
                    toast("Недостаточно товара на складе");
                } else if (response.code() == 409) {
                    toast("Товар с таким штрихкодом уже есть");
                } else {
                    toast("Ошибка сервера: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<Product> call, Throwable t) {
                toast("Нет связи с сервером");
            }
        };
    }

    private int parseInt(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
