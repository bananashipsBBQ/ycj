package com.example.ycj;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.appcompat.app.AppCompatActivity;

/**
 * 简单的启动页面，显示应用名称，并在短暂延迟后跳转到 HomeActivity 或 LoginActivity。
 */
@SuppressLint("CustomSplashScreen")
public class SplashActivity extends AppCompatActivity {
    private static final long SPLASH_DELAY_MS = 800;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            // Force LoginActivity for debugging/testing
            Intent i = new Intent(this, LoginActivity.class);

            // Original Logic:
            /*
            Intent i;
            if (LoginActivity.isLoggedIn(this)) {
                i = new Intent(this, HomeActivity.class);
            } else {
                i = new Intent(this, LoginActivity.class);
            }
            */
            startActivity(i);
            finish();
        }, SPLASH_DELAY_MS);
    }
}
