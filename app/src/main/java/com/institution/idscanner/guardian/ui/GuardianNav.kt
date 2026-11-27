package com.institution.idscanner.guardian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.institution.idscanner.guardian.ui.theme.Gold
import com.institution.idscanner.guardian.ui.theme.GuardianGreen

/**
 * Authorized guardian shell: green header (institution name + signed-in
 * email + logout), a student selector when several students are
 * linked, and bottom navigation across the four read-only tabs.
 * There is deliberately no admin / scan / edit destination.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuardianNav(vm: GuardianViewModel) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "today"
    val institutionName by vm.institutionName.collectAsState()
    val students by vm.students.collectAsState()
    val selected by vm.selectedStudent.collectAsState()

    val tabs = listOf(
        Triple("today", "আজকের হাজিরা", Icons.Filled.Today),
        Triple("week", "সাপ্তাহিক", Icons.Filled.DateRange),
        Triple("holidays", "ছুটি", Icons.Filled.Event),
        Triple("notifications", "নোটিফিকেশন", Icons.Filled.Notifications)
    )

    Scaffold(
        topBar = {
            Column(
                Modifier.fillMaxWidth().background(GuardianGreen)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            institutionName.ifBlank { "গার্ডিয়ান অ্যাপ" },
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (institutionName.isNotBlank()) {
                            Text(
                                "গার্ডিয়ান অ্যাপ",
                                color = Gold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        vm.verifiedEmail?.let { email ->
                            Text(
                                email,
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    IconButton(onClick = { vm.signOut() }) {
                        Icon(
                            Icons.Filled.Logout,
                            contentDescription = "লগআউট",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
                // Student selector: only when more than one student is linked.
                if (students.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(top = 8.dp)
                    ) {
                        students.forEachIndexed { index, linked ->
                            val isSelected =
                                linked.student.studentId == selected?.student?.studentId
                            FilterChip(
                                selected = isSelected,
                                onClick = { vm.selectStudent(linked.student.studentId) },
                                label = { Text(linked.student.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Gold,
                                    selectedLabelColor = GuardianGreen
                                )
                            )
                            if (index < students.size - 1) Spacer(Modifier.width(8.dp))
                        }
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar {
                tabs.forEach { (tabRoute, label, icon) ->
                    NavigationBarItem(
                        selected = route == tabRoute,
                        onClick = {
                            nav.navigate(tabRoute) {
                                popUpTo(nav.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label) }
                    )
                }
            }
        }
    ) { pad ->
        NavHost(
            nav,
            startDestination = "today",
            modifier = Modifier.padding(pad)
        ) {
            composable("today") { TodayScreen(vm) }
            composable("week") { WeeklyScreen(vm) }
            composable("holidays") { HolidaysScreen(vm) }
            composable("notifications") { NotificationsScreen(vm) }
        }
    }
}
