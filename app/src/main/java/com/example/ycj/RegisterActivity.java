package com.example.ycj;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.widget.Button;
import android.widget.EditText;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/**
 * 用户注册页面
 */
public class RegisterActivity extends AppCompatActivity {

    private EditText etUsername, etPassword, etConfirmPassword;
    private RadioGroup rgRole;
    private BookDbHelper dbHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        dbHelper = new BookDbHelper(this);

        etUsername = findViewById(R.id.et_username);
        etPassword = findViewById(R.id.et_password);
        etConfirmPassword = findViewById(R.id.et_confirm_password);
        rgRole = findViewById(R.id.rg_role);
        Button btnRegister = findViewById(R.id.btn_register);
        TextView tvGoLogin = findViewById(R.id.tv_go_login);

        tvGoLogin.setOnClickListener(v -> finish()); // 返回登录

        btnRegister.setOnClickListener(v -> {
            String username = etUsername.getText().toString().trim();
            String password = etPassword.getText().toString().trim();
            String confirmPassword = etConfirmPassword.getText().toString().trim();

            if (TextUtils.isEmpty(username)) {
                etUsername.setError("用户名不能为空");
                return;
            }

            if (TextUtils.isEmpty(password)) {
                etPassword.setError("密码不能为空");
                return;
            }

            if (!password.equals(confirmPassword)) {
                etConfirmPassword.setError("两次输入的密码不一致");
                return;
            }

            // 检查密码强度
            if (!SecurityUtils.isStrongPassword(password)) {
                etPassword.setError("密码必须包含大小写字母和数字，且至少8位");
                Toast.makeText(this, "密码安全性不足", Toast.LENGTH_SHORT).show();
                return;
            }

            int role = 0; // User
            int selectedId = rgRole.getCheckedRadioButtonId();
            if (selectedId == R.id.rb_admin) {
                role = 1; // Admin
            }

            boolean success = dbHelper.registerUser(username, password, role);
            if (success) {
                Toast.makeText(this, "注册成功，请登录", Toast.LENGTH_SHORT).show();
                finish();
            } else {
                Toast.makeText(this, "注册失败，用户名可能已存在", Toast.LENGTH_SHORT).show();
            }
        });
    }
}

