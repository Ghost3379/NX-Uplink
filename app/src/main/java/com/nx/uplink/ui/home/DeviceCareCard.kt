package com.nx.uplink.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nx.uplink.ui.components.TacticalSmiley
import com.nx.uplink.ui.theme.*

@Composable
fun DeviceCareCard(
    statusTitle: String = "Nominal",
    statusSubtitle: String = "Link active",
    actionLabel: String = "OPTIMISE NOW",
    isOptimal: Boolean = true,
    onActionClicked: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TacticalSmiley(
            size = 92.dp,
            tintColor = if (isOptimal) AmberBright else TextSecondary,
            isHappy = isOptimal
        )

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = statusTitle.uppercase(),
            color = TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = CircuitForem,
            letterSpacing = 2.sp
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
            text = statusSubtitle,
            color = TextSecondary,
            fontSize = 13.sp,
            fontFamily = TypewriterFont,
            fontWeight = FontWeight.Normal,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(18.dp))

        Button(
            onClick = onActionClicked,
            modifier = Modifier
                .fillMaxWidth(0.60f)
                .height(44.dp),
            shape = RoundedCornerShape(22.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = AmberBright,
                contentColor = OledBlack
            )
        ) {
            Text(
                text = actionLabel,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = CircuitForem,
                letterSpacing = 1.sp
            )
        }
    }
}
