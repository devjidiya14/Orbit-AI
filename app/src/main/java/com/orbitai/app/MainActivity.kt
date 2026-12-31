
package com.orbitai.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            OrbitDashboard(
                onOpenMultiSpace = {
                    val intent = packageManager
                        .getLaunchIntentForPackage(
                            "com.ludashi.dualspace"
                        )

                    if (intent != null) {
                        startActivity(intent)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrbitDashboard(
    onOpenMultiSpace: () -> Unit
) {

    var selectedGame by remember {
        mutableStateOf("Teen Patti Master")
    }

    var automationRunning by remember {
        mutableStateOf(false)
    }

    MaterialTheme {

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text("Orbit AI")
                    }
                )
            }
        ) { padding ->

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),

                verticalArrangement =
                    Arrangement.spacedBy(16.dp)
            ) {

                item {
                    Text(
                        "Game Automation Dashboard",
                        style = MaterialTheme.typography.headlineSmall
                    )
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text("Selected Game")

                            Text(
                                selectedGame,
                                style = MaterialTheme.typography.titleLarge
                            )

                            Button(
                                onClick = {
                                    selectedGame = "Teen Patti Master"
                                }
                            ) {
                                Text("Select Teen Patti Master")
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text("Clone Manager")

                            Text(
                                "Open Multi Space to manage your game clone."
                            )

                            Button(
                                onClick = onOpenMultiSpace,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Open Multi Space")
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text("Automation Controller")

                            Text(
                                if (automationRunning)
                                    "Status: Running"
                                else
                                    "Status: Stopped"
                            )

                            Button(
                                onClick = {
                                    automationRunning =
                                        !automationRunning
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (automationRunning)
                                        "Stop"
                                    else
                                        "Start"
                                )
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text("Automation History")
                            Text("No runs recorded yet.")
                        }
                    }
                }
            }
        }
    }
}
