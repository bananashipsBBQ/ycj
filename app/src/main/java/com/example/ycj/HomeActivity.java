package com.example.ycj;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;

/**
 * 主菜单页面，包含三个功能入口：图书导引、图书推荐（占位）、图书查询（占位）。
 */
public class HomeActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_home);

        // Buttons are now Cards (Views) in the new layout
        View guideBtn = findViewById(R.id.btnNavigation);
        View recommendBtn = findViewById(R.id.btnRecommendation);
        View queryBtn = findViewById(R.id.btnQuery);
        Button logoutBtn = findViewById(R.id.btnLogout);

        // 显示当前用户角色
        int role = LoginActivity.getUserRole(this);
        String roleName = (role == 1) ? "管理员" : "普通用户";
        setTitle("智慧书店 - " + roleName); // 设置 ActionBar 标题

        guideBtn.setOnClickListener(v -> startActivity(new Intent(HomeActivity.this, MainActivity.class)));
        recommendBtn.setOnClickListener(v -> startActivity(new Intent(HomeActivity.this, RecommendationActivity.class)));
        queryBtn.setOnClickListener(v -> startActivity(new Intent(HomeActivity.this, QueryActivity.class)));
        logoutBtn.setOnClickListener(v -> {
            LoginActivity.logout(HomeActivity.this);
            startActivity(new Intent(HomeActivity.this, LoginActivity.class));
            finish();
        });
    }
}
