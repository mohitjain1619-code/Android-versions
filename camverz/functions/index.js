const functions = require("firebase-functions");
const admin = require("firebase-admin");
admin.initializeApp();

// Deletes a user's post from their profile when the post is deleted from the main feed
exports.onDeletePost = functions.firestore
    .document("posts/{postId}")
    .onDelete(async (snap, context) => {
      const deletedPost = snap.data();
      const userId = deletedPost.userId;
      const postId = context.params.postId;

      const userPostRef = admin.firestore()
          .collection("users")
          .doc(userId)
          .collection("posts")
          .doc(postId);

      try {
        await userPostRef.delete();
        console.log(`Successfully deleted post ${postId} from user ${userId}'s profile.`);
      } catch (error) {
        console.error(`Error deleting post ${postId} from user ${userId}'s profile:`, error);
      }
    });
