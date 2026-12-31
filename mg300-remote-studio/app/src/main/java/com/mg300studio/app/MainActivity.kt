package com.mg300studio.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.mg300studio.app.ui.StudioApp
import com.mg300studio.app.viewmodel.StudioViewModel

class MainActivity : ComponentActivity() {
    private val vm: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { StudioApp(vm) }
    }

    override fun onResume() {
        super.onResume()
        vm.sync()
    }
}
