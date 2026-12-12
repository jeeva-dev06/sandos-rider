package com.sandos.rider.location

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.sandos.rider.R
import com.sandos.rider.data.api.BagColorTag
import com.sandos.rider.data.api.OrderStatus
import com.sandos.rider.data.api.PaymentMode
import com.sandos.rider.data.api.RiderOrder
import com.sandos.rider.domain.WaitPayCalculator
import com.sandos.rider.domain.WaitPayStatus
import com.sandos.rider.i18n.Lang
import com.sandos.rider.i18n.RiderStrings
import com.sandos.rider.i18n.S
import com.sandos.rider.util.Format

/** Pure, JVM-testable text spec for the active-delivery ongoing notification. */
data class LiveDeliveryNotificationSpec(
    val title: String,
    val body: String,
)

object RiderLiveNotification {
    private const val TAG = "RiderLiveNotification"
    const val CHANNEL_ID = "rider_live_delivery"
    const val NOTIFICATION_ID = 4108
    private const val EMBER = 0xFFFF5722.toInt()

    fun buildSpec(
        order: RiderOrder,
        bagColor: BagColorTag?,
        waitPay: WaitPayStatus?,
        lang: Lang,
    ): LiveDeliveryNotificationSpec {
        val shortNum = order.orderNumber.substringAfterLast('-').ifBlank { order.orderNumber }
        val bagTag = (bagColor ?: order.bagColor)?.name
        val orderHeader = if (bagTag != null) "#$shortNum $bagTag" else "#$shortNum"
        val dist = Format.distance(order.distanceKm)
        val pay = if (order.paymentMode == PaymentMode.COD) {
            "COD ${Format.rupees(order.codAmount)}"
        } else {
            RiderStrings.get(lang, S.PREPAID)
        }
        val title = "$orderHeader · $dist · $pay"

        val body = when {
            waitPay != null && !waitPay.stopped && (order.status == OrderStatus.AT_KITCHEN || order.status == OrderStatus.ASSIGNED) ->
                WaitPayCalculator.tickerText(waitPay, lang)
            order.status == OrderStatus.ASSIGNED || order.status == OrderStatus.AT_KITCHEN ->
                "${order.branch.name} · ${order.customer.name}"
            order.status == OrderStatus.ARRIVED_AT_DROP ->
                "${order.drop.area} · ${RiderStrings.get(lang, S.PIN_HINT)}"
            else ->
                "${order.drop.area} · ${order.customer.name}"
        }
        return LiveDeliveryNotificationSpec(title = title, body = body)
    }

    @SuppressLint("MissingPermission")
    fun sync(
        context: Context,
        order: RiderOrder?,
        bagColor: BagColorTag?,
        waitPay: WaitPayStatus?,
        lang: Lang,
    ) {
        val mgr = NotificationManagerCompat.from(context)
        if (order == null || !RiderLocationService.hasNotificationPermission(context)) {
            runCatching { mgr.cancel(NOTIFICATION_ID) }
            return
        }
        ensureChannel(context)
        val notification = buildNotification(context, order, bagColor, waitPay, lang)
        try {
            mgr.notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing notification permission for live delivery notification", e)
        }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.live_delivery_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(
        context: Context,
        order: RiderOrder,
        bagColor: BagColorTag?,
        waitPay: WaitPayStatus?,
        lang: Lang,
    ): Notification {
        val spec = buildSpec(order, bagColor, waitPay, lang)
        val preKitchen = order.status == OrderStatus.ASSIGNED || order.status == OrderStatus.AT_KITCHEN
        val lat = if (preKitchen) order.branch.lat else order.drop.lat
        val lng = if (preKitchen) order.branch.lng else order.drop.lng

        val launchPi = context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            PendingIntent.getActivity(
                context,
                10,
                launch,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng&mode=d"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val navPi = PendingIntent.getActivity(
            context,
            11,
            navIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setColor(EMBER)
            .setContentTitle(spec.title)
            .setContentText(spec.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(spec.body))
            .setContentIntent(launchPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_NAVIGATION)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(0, RiderStrings.get(lang, S.NAVIGATE), navPi)

        val phone = order.customer.phone.trim()
        if (phone.isNotEmpty()) {
            val callIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val callPi = PendingIntent.getActivity(
                context,
                12,
                callIntent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(0, RiderStrings.get(lang, S.CALL_CUSTOMER), callPi)
        }
        return builder.build()
    }
}
