package com.example.ycj;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

/**
 * Very small login screen for demo. Stores a "logged_in" flag in SharedPreferences.
 */
public class LoginActivity extends AppCompatActivity {
    private static final String PREFS = "ycj_prefs";
    private static final String KEY_LOGGED_IN = "logged_in";
    private static final String KEY_ROLE = "user_role";
    private static final String KEY_REMEMBER_ME = "remember_me";
    private static final String KEY_SAVED_USER = "saved_user"; // Not secure in production
    private static final String KEY_SAVED_PASS = "saved_pass"; // Not secure in production

    // 登录失败限制
    private static final int MAX_ATTEMPTS = 3;
    private static final long LOCKOUT_DURATION = 30000; // 30秒锁定
    private int loginAttempts = 0;
    private boolean isLocked = false;
    private Button btnLogin;
    private TextView tvRegister;
    private CheckBox cbRememberMe;
    private CheckBox cbPrivacyPolicy;
    private BookDbHelper dbHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        dbHelper = new BookDbHelper(this); // Initialize DB

        EditText etUser = findViewById(R.id.et_username);
        EditText etPass = findViewById(R.id.et_password);
        btnLogin = findViewById(R.id.btn_login);
        tvRegister = findViewById(R.id.tv_register);
        cbRememberMe = findViewById(R.id.cb_remember_me);
        cbPrivacyPolicy = findViewById(R.id.cb_privacy_policy);

        // Pre-fill if "Remember Me" was checked previously
        SharedPreferences sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        boolean remember = sp.getBoolean(KEY_REMEMBER_ME, false);
        if (remember) {
            etUser.setText(sp.getString(KEY_SAVED_USER, ""));
            etPass.setText(sp.getString(KEY_SAVED_PASS, ""));
            cbRememberMe.setChecked(true);
        }

        // 可选：添加提示让测试者知道账号
        etUser.setHint("用户名");

        tvRegister.setOnClickListener(v -> {
            startActivity(new Intent(this, RegisterActivity.class));
        });

        cbPrivacyPolicy.setOnCheckedChangeListener((buttonView, isChecked) -> {
            // Optional: Enable/Disable login button based on check state
            // btnLogin.setEnabled(isChecked);
        });

        btnLogin.setOnClickListener(v -> {
            if (isLocked) {
                Toast.makeText(this, "账户锁定中，请稍后重试", Toast.LENGTH_SHORT).show();
                return;
            }

            if (!cbPrivacyPolicy.isChecked()) {
                Toast.makeText(this, "请阅读并同意《隐私政策》和《用户协议》", Toast.LENGTH_SHORT).show();
                return;
            }

            String u = etUser.getText().toString().trim();
            String p = etPass.getText().toString().trim();

            if (TextUtils.isEmpty(u)) {
                etUser.setError("请输入用户名");
                return;
            }

            if (TextUtils.isEmpty(p)) {
                etPass.setError("请输入密码");
                return;
            }

            // 验证账号密码 (Database Check)
            int role = dbHelper.checkLogin(u, p);

            if (role != -1) {
                // 登录成功
                loginAttempts = 0;
                String roleName = (role == 1) ? "管理员" : "用户";
                Toast.makeText(this, roleName + " 登录成功", Toast.LENGTH_SHORT).show();

                SharedPreferences.Editor editor = sp.edit();
                editor.putBoolean(KEY_LOGGED_IN, true);
                editor.putInt(KEY_ROLE, role);

                // Handle "Remember Me"
                if (cbRememberMe.isChecked()) {
                    editor.putBoolean(KEY_REMEMBER_ME, true);
                    editor.putString(KEY_SAVED_USER, u);
                    editor.putString(KEY_SAVED_PASS, p); // Warning: Plain text storage is not secure for production
                } else {
                    editor.remove(KEY_REMEMBER_ME);
                    editor.remove(KEY_SAVED_USER);
                    editor.remove(KEY_SAVED_PASS);
                }
                editor.apply();

                startActivity(new Intent(this, HomeActivity.class));
                finish();
            } else {
                // 登录失败
                loginAttempts++;
                int remaining = MAX_ATTEMPTS - loginAttempts;

                if (remaining > 0) {
                    etPass.setError("用户名或密码错误，剩余尝试次数: " + remaining);
                    etPass.setText(""); // 清空密码框
                } else {
                    lockoutUser();
                }
            }
        });
    }

    private void lockoutUser() {
        isLocked = true;
        btnLogin.setEnabled(false);
        btnLogin.setText("账户已锁定 (30s)");
        Toast.makeText(this, "尝试次数过多，账户已锁定", Toast.LENGTH_LONG).show();

        new Handler().postDelayed(() -> {
            isLocked = false;
            loginAttempts = 0;
            btnLogin.setEnabled(true);
            btnLogin.setText("登录");
            Toast.makeText(this, "锁定解除，请重试", Toast.LENGTH_SHORT).show();
        }, LOCKOUT_DURATION);
    }

    public static boolean isLoggedIn(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getBoolean(KEY_LOGGED_IN, false);
    }

    public static int getUserRole(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return sp.getInt(KEY_ROLE, 0); // Default 0 (User)
    }

    public static void logout(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        sp.edit().putBoolean(KEY_LOGGED_IN, false).apply();
    }
}
