package dev.mazzagotte.strike3.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropPortrait
import androidx.compose.material.icons.filled.LibraryAdd
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The + menu, sliding up over whatever tab you're on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSheet(onOne: () -> Unit, onStack: () -> Unit, onPost: () -> Unit, onClose: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = Color(0xFF15181C),
        contentColor = Color(0xFFF1F3F5),
        dragHandle = null,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("What are we adding?", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
            }
            Choice("One card", "Front, back, then check the details.", Icons.Filled.CropPortrait, false) { onClose(); onOne() }
            Choice("Whole stack", "Shoot them all, finish details later.", Icons.Filled.LibraryAdd, false) { onClose(); onStack() }
            Choice("New post", "Make an Instagram post right now.", Icons.Filled.PhotoCamera, true) { onClose(); onPost() }
        }
    }
}

@Composable
private fun Choice(title: String, text: String, icon: ImageVector, gold: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(12.dp), color = Color(0xFF1C2025),
        border = BorderStroke(1.dp, Color(0xFF343941)), modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(60.dp, 50.dp).clip(SlantShape).background(if (gold) GoldBrush else SilverBrush), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (gold) OnGold else Color(0xFF15181C), modifier = Modifier.size(30.dp))
            }
            Column {
                Text(title, fontFamily = Bebas, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = 1.sp, color = if (gold) Color(0xFFF2C14E) else Color(0xFFF1F3F5))
                Text(text, fontSize = 14.sp, lineHeight = 20.sp, color = Color(0xFFC3C8CF))
            }
        }
    }
}
