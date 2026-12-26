package org.kmp.jni.rust.example.android;

import android.app.Activity;
import android.os.Bundle;
import android.widget.TextView;

import org.kmp.jni.rust.example.HelloRustJni;

public class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        view.setText(new HelloRustJni().greeting());
        setContentView(view);
    }
}
