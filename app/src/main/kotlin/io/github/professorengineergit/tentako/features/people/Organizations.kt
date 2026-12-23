package io.github.professorengineergit.tentako.features.people

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import io.github.professorengineergit.tentako.BuildConfig
import io.github.professorengineergit.tentako.R
import io.github.professorengineergit.tentako.core.Hosts
import io.github.professorengineergit.tentako.data.AppGraph
import io.github.professorengineergit.tentako.ui.GroupCard
import io.github.professorengineergit.tentako.ui.MainViewModel
import io.github.professorengineergit.tentako.ui.SectionHeader
import io.github.professorengineergit.tentako.ui.TentakoIcons

/** why an organization can be missing depends on how the account signed in, and so does the page that helps */
enum class OrgAccess(@StringRes val text: Int) {
    /** signed in with the browser: organizations have to let the app in */
    APP(R.string.people_org_missing_app),
    /** a token somebody made: its permissions decide */
    TOKEN(R.string.people_org_missing_token),
    ;

    companion object {
        // GitHub marks tokens it gave to an app with this prefix
        fun of(token: String?, clientId: String, enterprise: Boolean): OrgAccess =
            if (token?.startsWith("gho_") == true && clientId.isNotBlank() && !enterprise) APP else TOKEN

        fun url(token: String?, clientId: String, web: String, enterprise: Boolean): String = when {
            of(token, clientId, enterprise) == APP -> "$web/settings/connections/applications/$clientId"
            token?.startsWith("github_pat_") == true -> "$web/settings/personal-access-tokens"
            else -> "$web/settings/tokens"
        }
    }
}

/** always there under your own organizations: GitHub leaves blocked ones out without saying so */
@Composable
fun MissingOrganizationRow(main: MainViewModel) {
    val token = AppGraph.session.token
    val access = OrgAccess.of(token, BuildConfig.GITHUB_CLIENT_ID, Hosts.enterprise)
    ListItem(
        headlineContent = { Text(stringResource(R.string.people_org_missing)) },
        supportingContent = { Text(stringResource(access.text)) },
        leadingContent = { Icon(Icons.Outlined.Info, null) },
        trailingContent = { Icon(TentakoIcons.OpenInNew, stringResource(R.string.open_in_web)) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable { main.webLink = OrgAccess.url(token, BuildConfig.GITHUB_CLIENT_ID, Hosts.web, Hosts.enterprise) },
    )
}

private const val SHOWN = 4

/** organizations with their names; your own always end with the hint about missing ones */
@Composable
fun OrganizationSection(p: Profile, own: Boolean, main: MainViewModel) {
    if (p.organizations.isEmpty() && !own) return
    val signedIn = !PeopleApi.demo && !AppGraph.session.guest
    Column {
        SectionHeader(stringResource(R.string.people_organisations))
        GroupCard {
            p.organizations.take(SHOWN).forEach { org ->
                AccountRow(org, square = true) { main.navigate(PeopleFeature.screen("org", org.login)) }
            }
            if (p.organizations.size > SHOWN) {
                LinkRow(stringResource(R.string.people_show_all, p.organizations.size), TentakoIcons.Accounts) { main.navigate(PeopleFeature.screen("orgs", p.login)) }
            }
            if (own && signedIn) MissingOrganizationRow(main)
        }
    }
}
