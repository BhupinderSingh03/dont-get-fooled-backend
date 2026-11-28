package db.migration

import org.flywaydb.core.api.migration.BaseJavaMigration
import org.flywaydb.core.api.migration.Context
import java.sql.Timestamp
import java.time.Instant
import javax.imageio.ImageIO

/**
 * Attaches the bundled example illustrations (src/main/resources/seed-images) to the
 * editorial posts that already exist on the live site, matched by exact title.
 * On a fresh database (tests, local dev) no titles match and nothing happens.
 */
class V4__Example_images : BaseJavaMigration() {

    private val imagesByTitle = mapOf(
        "\"You are under digital arrest\": the video call that empties savings" to "digital-arrest.jpg",
        "\"Your KYC has expired, account will be blocked today\": how fake KYC messages work" to "fake-kyc.jpg",
        "\"Enter your UPI PIN to receive the money\": the one rule that stops this scam" to "upi-pin.jpg",
        "\"Drugs found in a parcel in your name\": the fake courier call" to "courier-call.jpg",
        "\"Earn ₹5,000 a day liking YouTube videos\": how the part-time task job trap works" to "task-job.jpg",
        "\"Your electricity will be disconnected tonight at 9:30 PM\": the fake bill SMS" to "electricity-bill.jpg",
        "\"1,500 sq ft flat\": why you may be paying for space you can't use" to "carpet-area.jpg",
    )

    override fun migrate(context: Context) {
        val connection = context.connection
        for ((title, file) in imagesByTitle) {
            val bytes = javaClass.getResourceAsStream("/seed-images/$file")?.use { it.readBytes() } ?: continue
            val image = ImageIO.read(bytes.inputStream()) ?: continue
            val postId = connection.prepareStatement("SELECT id FROM posts WHERE title = ? AND has_image = FALSE").use { st ->
                st.setString(1, title)
                st.executeQuery().use { rs -> if (rs.next()) rs.getObject(1) else null }
            } ?: continue
            connection.prepareStatement(
                "INSERT INTO post_images (post_id, content_type, data, width, height, created_at) VALUES (?, ?, ?, ?, ?, ?)",
            ).use { st ->
                st.setObject(1, postId)
                st.setString(2, "image/jpeg")
                st.setBytes(3, bytes)
                st.setInt(4, image.width)
                st.setInt(5, image.height)
                st.setTimestamp(6, Timestamp.from(Instant.now()))
                st.executeUpdate()
            }
            connection.prepareStatement("UPDATE posts SET has_image = TRUE WHERE id = ?").use { st ->
                st.setObject(1, postId)
                st.executeUpdate()
            }
        }
    }
}
