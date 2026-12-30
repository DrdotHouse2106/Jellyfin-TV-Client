package org.jellyfin.androidtv.auth.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jellyfin.androidtv.tvclient.ProblemReports
import org.jellyfin.sdk.model.api.UserDto

/**
 * Repository to get the current authenticated user.
 */
interface UserRepository {
	val currentUser: StateFlow<UserDto?>

	fun setCurrentUser(user: UserDto?)
}

class UserRepositoryImpl : UserRepository {
	override val currentUser = MutableStateFlow<UserDto?>(null)

	override fun setCurrentUser(user: UserDto?) {
		// Jellyfin-TV-Client: Protokoll des vorigen Benutzers verwerfen
		val previous = currentUser.value
		if (previous != null && previous.id != user?.id) ProblemReports.onUserChanged()
		currentUser.value = user
	}
}
