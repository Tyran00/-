package com.example.warehouse;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {

    private final List<Product> allProducts = new ArrayList<>();
    private final List<Product> visibleProducts = new ArrayList<>();
    private ProductAdapter adapter;
    private ApiService api;
    private TextView summaryText;
    private EditText searchInput;
    private Button addButton;
    private String userRole = "client";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        SharedPreferences prefs = getSharedPreferences(LoginActivity.PREFS_NAME, MODE_PRIVATE);
        userRole = getIntent().getStringExtra(LoginActivity.KEY_ROLE);
        if (userRole == null || userRole.isEmpty()) {
            userRole = prefs.getString(LoginActivity.KEY_ROLE, "client");
        }

        if (ApiClient.get() == null) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        api = ApiClient.get();
        summaryText = findViewById(R.id.summaryText);
        searchInput = findViewById(R.id.searchInput);
        addButton = findViewById(R.id.addButton);

        boolean canManageStock = "admin".equals(userRole) || "packer".equals(userRole);
        addButton.setVisibility(canManageStock ? View.VISIBLE : View.GONE);

        adapter = new ProductAdapter(visibleProducts);
        ListView listView = findViewById(R.id.listView);
        listView.setAdapter(adapter);

        if (canManageStock) {
            listView.setOnItemClickListener((parent, view, position, id) ->
                    showMovementDialog(visibleProducts.get(position)));
            listView.setOnItemLongClickListener((parent, view, position, id) -> {
                confirmDelete(visibleProducts.get(position));
                return true;
            });
        }

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter(s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) { }
        });

        addButton.setOnClickListener(v -> showAddDialog());

        Button refreshButton = findViewById(R.id.refreshButton);
        refreshButton.setOnClickListener(v -> loadProducts());

        loadProducts();
    }

    private void loadProducts() {
        summaryText.setText("Загрузка товаров... (роль: " + userRole + ")");
        api.getProducts().enqueue(new Callback<List<Product>>() {
            @Override
            public void onResponse(Call<List<Product>> call, Response<List<Product>> response) {
                if (response.isSuccessful() && response.body() != null) {
                    allProducts.clear();
                    allProducts.addAll(response.body());
                    String query = searchInput.getText() != null ? searchInput.getText().toString() : "";
                    applyFilter(query);
                } else {
                    summaryText.setText("Ошибка сервера: " + response.code());
                    toast("Ошибка сервера: " + response.code());
                }
            }

            @Override
            public void onFailure(Call<List<Product>> call, Throwable t) {
                summaryText.setText("Нет связи с сервером");
                toast("Нет связи с сервером: " + t.getMessage());
            }
        });
    }

    private void applyFilter(String query) {
        String q = query == null ? "" : query.trim().toLowerCase();
        visibleProducts.clear();
        int totalUnits = 0;

        for (Product p : allProducts) {
            totalUnits += p.quantity;
            boolean matchesName = p.name != null && p.name.toLowerCase().contains(q);
            boolean matchesBarcode = p.barcode != null && p.barcode.toLowerCase().contains(q);
            if (q.isEmpty() || matchesName || matchesBarcode) {
                visibleProducts.add(p);
            }
        }

        adapter.notifyDataSetChanged();
        summaryText.setText("Роль: " + userRole + " • Позиций: " + visibleProducts.size()
                + " из " + allProducts.size() + " • На складе: " + totalUnits + " шт.");
    }

    private void showAddDialog() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 8);

        EditText name = new EditText(this);
        name.setHint("Название товара");
        name.setSingleLine(true);

        EditText barcode = new EditText(this);
        barcode.setHint("Штрихкод / артикул (необязательно)");
        barcode.setSingleLine(true);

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

    private void showMovementDialog(Product product) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 24, 48, 8);

        TextView info = new TextView(this);
        info.setText("Текущий остаток: " + product.quantity + " шт.");
        info.setTextSize(15f);
        info.setPadding(0, 0, 0, 16);

        EditText qty = new EditText(this);
        qty.setHint("Введите количество");
        qty.setInputType(InputType.TYPE_CLASS_NUMBER);

        layout.addView(info);
        layout.addView(qty);

        new AlertDialog.Builder(this)
                .setTitle(product.name)
                .setView(layout)
                .setPositiveButton("Приход (+)", (d, w) -> sendMovement(product, "in", qty))
                .setNegativeButton("Расход (-)", (d, w) -> sendMovement(product, "out", qty))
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
                .setTitle("Удалить товар?")
                .setMessage("«" + product.name + "» будет удалён со склада.")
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

    private Callback<Product> reloadCallback() {
        return new Callback<Product>() {
            @Override
            public void onResponse(Call<Product> call, Response<Product> response) {
                if (response.isSuccessful()) {
                    loadProducts();
                } else if (response.code() == 400) {
                    toast("Недостаточно товара на складе");
                } else if (response.code() == 403) {
                    toast("Недостаточно прав для действия");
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

    private class ProductAdapter extends ArrayAdapter<Product> {

        ProductAdapter(List<Product> items) {
            super(MainActivity.this, 0, items);
        }

        @NonNull
        @Override
        public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
            View itemView = convertView;
            if (itemView == null) {
                itemView = LayoutInflater.from(getContext()).inflate(R.layout.item_product, parent, false);
            }

            Product product = getItem(position);
            TextView titleView = itemView.findViewById(R.id.productName);
            TextView barcodeView = itemView.findViewById(R.id.productBarcode);
            TextView qtyView = itemView.findViewById(R.id.productQuantity);

            if (product != null) {
                titleView.setText(product.name != null ? product.name : "Без названия");

                if (product.barcode != null && !product.barcode.trim().isEmpty()) {
                    barcodeView.setVisibility(View.VISIBLE);
                    barcodeView.setText("Штрихкод: " + product.barcode);
                } else {
                    barcodeView.setVisibility(View.GONE);
                }

                qtyView.setText(product.quantity + " шт.");
                if (product.quantity <= 0) {
                    qtyView.setTextColor(Color.parseColor("#B91C1C"));
                    qtyView.setBackgroundColor(Color.parseColor("#FEE2E2"));
                } else {
                    qtyView.setTextColor(Color.parseColor("#14532D"));
                    qtyView.setBackgroundColor(Color.parseColor("#DCFCE7"));
                }
            }

            return itemView;
        }
    }
}
