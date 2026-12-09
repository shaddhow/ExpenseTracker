package com.example.expensetracker

import android.content.Context
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions

/**
 * Syncs local SQLite transactions and budget/profile settings with Cloud Firestore
 * when the user is signed in with Google.
 */
object CloudSyncManager {

    private val db: FirebaseFirestore by lazy { FirebaseFirestore.getInstance() }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun txCollection(uid: String) = userDoc(uid).collection("transactions")

    fun uploadTransaction(tx: Transaction) {
        val uid = AuthManager.currentUser()?.uid ?: return
        val data = hashMapOf(
            "id" to tx.id,
            "title" to tx.title,
            "category" to tx.category.name,
            "amount" to tx.amount,
            "isIncome" to tx.isIncome,
            "timeMillis" to tx.timeMillis
        )
        txCollection(uid).document(tx.id.toString()).set(data)
    }

    fun deleteTransaction(id: Long) {
        val uid = AuthManager.currentUser()?.uid ?: return
        txCollection(uid).document(id.toString()).delete()
    }

    fun saveProfile(name: String, budget: Long) {
        val uid = AuthManager.currentUser()?.uid ?: return
        val data = hashMapOf(
            "name" to name,
            "monthlyBudget" to budget,
            "updatedAt" to System.currentTimeMillis()
        )
        userDoc(uid).set(data, SetOptions.merge())
    }

    /**
     * Two-way sync between local SQLite and Firestore for the signed-in user.
     */
    fun syncNow(context: Context, onComplete: (Boolean, String) -> Unit) {
        val user = AuthManager.currentUser()
        if (user == null) {
            onComplete(false, "Not signed in")
            return
        }
        val uid = user.uid

        // 1. Push local profile settings
        val localName = UserManager.getUserName(context).ifEmpty { user.displayName ?: "Friend" }
        val localBudget = UserManager.getMonthlyBudget(context)
        saveProfile(localName, localBudget)

        // 2. Fetch cloud transactions & merge with local SQLite
        txCollection(uid).get()
            .addOnSuccessListener { snapshot ->
                val localList = TransactionRepository.getAll(context)
                val localKeys = localList.map { "${it.timeMillis}|${it.amount}|${it.title}" }.toHashSet()
                val cloudIds = HashSet<Long>()
                var pulled = 0

                for (doc in snapshot.documents) {
                    val cloudId = doc.getLong("id") ?: doc.id.toLongOrNull() ?: continue
                    cloudIds.add(cloudId)

                    val title = doc.getString("title") ?: continue
                    val catName = doc.getString("category") ?: Category.OTHER.name
                    val category = runCatching { Category.valueOf(catName) }.getOrDefault(Category.OTHER)
                    val amount = doc.getLong("amount") ?: 0L
                    val isIncome = doc.getBoolean("isIncome") ?: false
                    val timeMillis = doc.getLong("timeMillis") ?: System.currentTimeMillis()

                    val key = "$timeMillis|$amount|$title"
                    if (!localKeys.contains(key) && amount > 0) {
                        TransactionRepository.add(
                            context, title, category, amount, isIncome, timeMillis, syncToCloud = false
                        )
                        pulled++
                    }
                }

                // Upload any local-only transactions to cloud
                var pushed = 0
                for (tx in localList) {
                    if (!cloudIds.contains(tx.id)) {
                        uploadTransaction(tx)
                        pushed++
                    }
                }

                onComplete(true, "Synced ($pulled downloaded, $pushed uploaded)")
            }
            .addOnFailureListener { e ->
                onComplete(false, e.localizedMessage ?: "Cloud sync failed")
            }
    }

    /**
     * Deletes the signed-in user's Firestore transactions and profile document.
     */
    fun deleteAllCloudData(onComplete: (Boolean, String?) -> Unit) {
        val uid = AuthManager.currentUser()?.uid
        if (uid == null) {
            onComplete(true, null)
            return
        }
        txCollection(uid).get()
            .addOnSuccessListener { snapshot ->
                val batch = db.batch()
                for (doc in snapshot.documents) {
                    batch.delete(doc.reference)
                }
                batch.delete(userDoc(uid))
                batch.commit()
                    .addOnSuccessListener { onComplete(true, null) }
                    .addOnFailureListener { e -> onComplete(false, e.localizedMessage) }
            }
            .addOnFailureListener { e ->
                onComplete(false, e.localizedMessage)
            }
    }
}
