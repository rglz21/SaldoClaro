package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.ImportExport
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalFinanceColors

data class BottomDockItem(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

/**
 * TopAppBar bell action button with a crisp pending-confirmation count badge.
 * Preserves a full 48.dp touch target while visually matching the circular bordered menu button.
 */
@Composable
fun PendingBellActionButton(
    pendingCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val financeColors = LocalFinanceColors.current
    val badgeText = if (pendingCount > 99) "99+" else pendingCount.toString()
    val cd = if (pendingCount > 0) {
        "Por confirmar: $pendingCount movimientos pendientes"
    } else {
        "Movimientos por confirmar"
    }

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("topbar_pending_bell_button"),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (pendingCount > 0) financeColors.raisedSurface else financeColors.elevatedSurface)
                .border(
                    width = if (pendingCount > 0) 1.5.dp else 1.dp,
                    color = if (pendingCount > 0) MaterialTheme.colorScheme.primary else financeColors.interactiveBorder,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (pendingCount > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications,
                contentDescription = cd,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }

        if (pendingCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 1.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .border(1.dp, MaterialTheme.colorScheme.background, RoundedCornerShape(999.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
                    .testTag("topbar_pending_bell_badge"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeText,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Floating pill navigation bar paired with a circular '+' action button on the right,
 * matching FinanR's monochrome dark bordered aesthetic.
 */
@Composable
fun FloatingBottomDock(
    items: List<BottomDockItem>,
    currentRoute: String,
    onSelectRoute: (String) -> Unit,
    onPrimaryAddClick: () -> Unit,
    addContentDescription: String,
    addTestTag: String,
    modifier: Modifier = Modifier,
) {
    val financeColors = LocalFinanceColors.current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Floating Pill Bar (Resumen, Cuentas, Movimientos, Metas)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, financeColors.interactiveBorder),
                shadowElevation = 8.dp,
                modifier = Modifier.weight(1f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEach { item ->
                        val selected = currentRoute == item.route
                        val itemShape = RoundedCornerShape(22.dp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(itemShape)
                                .background(
                                    if (selected) financeColors.raisedSurface else Color.Transparent
                                )
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            width = 1.dp,
                                            color = financeColors.activeBorder,
                                            shape = itemShape,
                                        )
                                    } else Modifier
                                )
                                .clickable { onSelectRoute(item.route) }
                                .padding(vertical = 6.dp, horizontal = 2.dp)
                                .testTag("nav_bar_${item.route}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                    contentDescription = item.label,
                                    tint = if (selected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = item.label,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // Separate Floating Circular '+' Button
            Surface(
                onClick = onPrimaryAddClick,
                shape = CircleShape,
                color = financeColors.raisedSurface,
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .size(58.dp)
                    .testTag(addTestTag),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = addContentDescription,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
    }
}

/**
 * Hamburger menu drawer containing secondary sections and app tools:
 * Análisis, Pagos frecuentes, Categorías, Exportar e importar, y Notificaciones.
 */
@Composable
fun FinanRNavigationDrawerSheet(
    currentRoute: String,
    isCategoriesTabSelected: Boolean,
    pendingDetectedCount: Int = 0,
    onCloseDrawer: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenScheduledPayments: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenPendingConfirmations: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenNotifications: () -> Unit,
) {
    val financeColors = LocalFinanceColors.current

    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        drawerContentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.widthIn(max = 310.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Drawer Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "FinanR",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Herramientas y configuración",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BorderedIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Cerrar menú",
                    onClick = onCloseDrawer,
                    buttonSize = 36.dp,
                    iconSize = 18.dp,
                    modifier = Modifier.testTag("drawer_close_button"),
                )
            }

            HorizontalDivider(color = financeColors.subtleBorder)

            Text(
                text = "FINANZAS Y CONTROL",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )

            DrawerMenuItemCard(
                icon = Icons.Rounded.Analytics,
                title = "Análisis",
                subtitle = "Gráficas, ingresos, gastos y flujo",
                selected = currentRoute == "analytics" && !isCategoriesTabSelected,
                onClick = onOpenAnalytics,
                testTag = "drawer_item_analytics",
            )

            DrawerMenuItemCard(
                icon = Icons.Rounded.EventRepeat,
                title = "Pagos frecuentes",
                subtitle = "Suscripciones y pagos programados",
                selected = currentRoute == "scheduled",
                onClick = onOpenScheduledPayments,
                testTag = "drawer_item_scheduled",
            )

            DrawerMenuItemCard(
                icon = Icons.Rounded.Category,
                title = "Categorías y presupuestos",
                subtitle = "Personaliza categorías y límites",
                selected = currentRoute == "analytics" && isCategoriesTabSelected,
                onClick = onOpenCategories,
                testTag = "drawer_item_categories",
            )

            HorizontalDivider(color = financeColors.subtleBorder)

            Text(
                text = "DATOS Y RECORDATORIOS",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )

            DrawerMenuItemCard(
                icon = Icons.Rounded.MarkEmailUnread,
                title = "Por confirmar",
                subtitle = if (pendingDetectedCount > 0) {
                    "$pendingDetectedCount movimiento${if (pendingDetectedCount == 1) "" else "s"} de WhatsApp, SMS o correo"
                } else {
                    "Cobros detectados de WhatsApp, SMS y correo"
                },
                selected = false,
                badgeText = if (pendingDetectedCount > 0) pendingDetectedCount.toString() else null,
                onClick = onOpenPendingConfirmations,
                testTag = "drawer_item_pending_confirmations",
            )

            DrawerMenuItemCard(
                icon = Icons.Rounded.ImportExport,
                title = "Exportar e importar",
                subtitle = "Respaldo completo JSON y CSV",
                selected = false,
                onClick = onOpenBackup,
                testTag = "drawer_item_backup",
            )

            DrawerMenuItemCard(
                icon = Icons.Rounded.NotificationsActive,
                title = "Notificaciones",
                subtitle = "Alertas de cortes, pagos y detección",
                selected = false,
                onClick = onOpenNotifications,
                testTag = "drawer_item_notifications",
            )

            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DrawerMenuItemCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    badgeText: String? = null,
    onClick: () -> Unit,
    testTag: String,
) {
    val financeColors = LocalFinanceColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) financeColors.raisedSurface else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else financeColors.interactiveBorder,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(financeColors.elevatedSurface)
                    .border(1.dp, financeColors.subtleBorder, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!badgeText.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}
