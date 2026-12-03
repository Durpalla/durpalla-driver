package com.durpalla.driver.domain

import java.time.LocalDate
import java.time.LocalDateTime

enum class VehicleType(val label: String, val emoji: String) {
    SPEEDBOAT("Speedboat", "🚤"), BOAT("Boat", "⛴️"), TAXI("Taxi", "🚕"), MICROBUS("Microbus", "🚐")
}

/** A time window a driver/vehicle is committed for. End is exclusive. */
data class TimeSlot(val start: LocalDateTime, val end: LocalDateTime) {
    init { require(end.isAfter(start)) { "Slot end must be after start" } }
    fun overlaps(other: TimeSlot): Boolean = start.isBefore(other.end) && other.start.isBefore(end)
}

data class Customer(val name: String, val rating: Double, val trips: Int)

enum class RequestStatus { OPEN, BIDDING, ASSIGNED, EXPIRED, CANCELLED }

data class TripRequest(
    val id: String,
    val vehicleType: VehicleType,
    val from: String,
    val to: String,
    val slot: TimeSlot,
    val passengers: Int,
    val customer: Customer,
    val suggestedMin: Int,
    val suggestedMax: Int,
    val bidsCount: Int,
    val expiresInSec: Int,
    val note: String = "",
    val distanceKm: Double = 0.0,
    val status: RequestStatus = RequestStatus.OPEN,
) {
    /** Never 0 — older API builds could omit boat rates and send null→0. */
    val displaySuggestedMin: Int get() = suggestedMin.takeIf { it > 0 } ?: 2000
    val displaySuggestedMax: Int
        get() {
            val min = displaySuggestedMin
            val max = suggestedMax.takeIf { it > 0 } ?: (min * 115 / 100)
            return max.coerceAtLeast(min)
        }
    val bidChipAmounts: List<Int>
        get() {
            val min = displaySuggestedMin
            val max = displaySuggestedMax
            return listOf(min, (min + max) / 2, max).distinct()
        }
}

enum class BidStatus(val label: String) { PENDING("Pending"), WON("Won"), LOST("Lost"), EXPIRED("Expired") }

data class Bid(
    val id: String,
    val requestId: String,
    val request: TripRequest,
    val amount: Int,
    val note: String,
    val status: BidStatus,
)

enum class TripStatus {
    UPCOMING, ON_THE_WAY, ARRIVED, IN_PROGRESS, COMPLETED, CANCELLED;

    val canCall: Boolean
        get() = when (this) {
            UPCOMING, ON_THE_WAY, ARRIVED, IN_PROGRESS -> true
            COMPLETED, CANCELLED -> false
        }
}

enum class PaymentMethod(val label: String) { CASH("Cash"), BKASH("bKash"), NAGAD("Nagad"), BANK("Bank") }

data class Trip(
    val id: String,
    val code: String,
    val vehicleType: VehicleType,
    val from: String,
    val to: String,
    val slot: TimeSlot,
    val passengers: Int,
    val customer: Customer,
    val fare: Int,
    val advancePaid: Int,
    val status: TripStatus,
    val paymentMethod: PaymentMethod? = null,
    val ratingGiven: Int? = null,
    val fromPredefined: Boolean = false,
    /** trip.callLog from the API (see docs/calling-contract.md). */
    val callLog: List<com.durpalla.driver.call.CallLogEntry> = emptyList(),
    val commission: Int = 0,
)

data class PredefinedTrip(
    val id: String,
    val vehicleType: VehicleType,
    val from: String,
    val to: String,
    /** HH:MM when [openAnyTime] is false; ignored otherwise. */
    val departure: String,
    val days: Set<String>,
    val seats: Int,
    val rent: Int,
    val active: Boolean,
    /** When true, customers can book for any departure time. */
    val openAnyTime: Boolean = false,
)

data class Rating(val customer: String, val stars: Int, val comment: String, val date: LocalDate, val tripCode: String)

data class Vehicle(
    val id: String = "",
    val name: String,
    val type: VehicleType,
    val reg: String,
    val seats: Int,
    val verified: Boolean,
    val isPrimary: Boolean = false,
)

data class DocumentItem(
    val name: String,
    val status: DocStatus,
    val type: String = "",
    val note: String = "",
    val viewPath: String? = null,
)
enum class DocStatus(val label: String) {
    VERIFIED("Verified"),
    UNDER_REVIEW("Under review"),
    MISSING("Upload"),
    EXPIRING("Expiring soon"),
    REJECTED("Rejected"),
}

data class Driver(
    val name: String,
    val phone: String,
    val rating: Double,
    val totalTrips: Int,
    val area: String,
    val vehicles: List<Vehicle>,
    val documents: List<DocumentItem>,
    val id: String = "",
    val kycComplete: Boolean = false,
    val kycStatus: String = "",
    val kycNote: String = "",
    val canBid: Boolean = false,
    val online: Boolean = true,
    val walletBalance: Int = 0,
    val hasWithdrawPin: Boolean = false,
    val hasPassword: Boolean = true,
    val serviceStoppageCount: Int = 0,
    val avatarUrl: String? = null,
) {
    /** Prefer real name; fall back to phone so Home/Profile are never blank. */
    val displayName: String get() = name.trim().ifBlank { phone.trim() }
    val needsDisplayName: Boolean get() = name.trim().length < 2
    val needsPassword: Boolean get() = !hasPassword
    val needsKycResubmit: Boolean
        get() = !kycComplete && (
            kycStatus.equals("rejected", true) ||
                kycStatus.equals("cancelled", true) ||
                documents.any { it.status == DocStatus.REJECTED || it.status == DocStatus.MISSING }
            )
    companion object {
        /** Before GET me has loaded (not sample data: every field is blank). */
        val Empty = Driver("", "", 0.0, 0, "", emptyList(), emptyList())
    }
}

data class ServiceStoppage(
    val id: Int,
    val name: String,
    val cityName: String = "",
    val selected: Boolean = false,
)

enum class TxType { EARNING, COMMISSION, WITHDRAWAL, ADJUSTMENT }
data class WalletTx(val id: String, val title: String, val date: LocalDate, val amount: Int, val type: TxType)

data class WithdrawAccount(val method: PaymentMethod, val account: String, val id: String = "")

data class EarningsSummary(
    val walletBalance: Int,
    val pendingSettlement: Int,
    val nextPayout: String,
    val today: Int,
    val todayTrips: Int,
    val daily: List<Pair<String, Int>>,
    val weekTotal: Int,
    val weekChangePct: Int,
    val weekTrips: Int,
    val weekCommission: Int,
    val commissionPercent: Int = Commission.RATE_PERCENT,
) {
    companion object { val Empty = EarningsSummary(0, 0, "", 0, 0, emptyList(), 0, 0, 0, 0) }
}

data class TripLine(val date: String, val code: String, val method: PaymentMethod, val gross: Int, val commission: Int)

/** Reconciliation for a period. All money in BDT (৳). */
data class Reconciliation(
    val period: String,
    val completedTrips: Int,
    val gross: Int,
    val commission: Int,
    val paidOut: Int,
    val withdrawals: Int,
    val cashCollected: Int,
    val lines: List<TripLine>,
) {
    val net: Int get() = gross - commission
    /** Platform still owes driver after cash already held by the driver and payouts. */
    val pendingSettlement: Int get() = net - paidOut - cashCollected
    val commissionDueOnCash: Int get() = Commission.of(cashCollected)
}

/** Feed item from GET notifications; text is built on device from the event (localised). */
data class AppNotification(val title: com.durpalla.driver.i18n.UiText, val body: com.durpalla.driver.i18n.UiText, val time: String, val unread: Boolean, val id: String = "", val route: String? = null)
