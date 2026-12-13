package nz.volunteer.mowroute.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import nz.volunteer.mowroute.data.RunEntity
import nz.volunteer.mowroute.ui.home.HomeViewModel
import nz.volunteer.mowroute.ui.delivery.DeliveryScreen
import nz.volunteer.mowroute.ui.plan.PlanScreen
import nz.volunteer.mowroute.ui.review.ReviewScreen
import nz.volunteer.mowroute.ui.summary.SummaryScreen
import nz.volunteer.mowroute.ui.scan.ScanScreen
import nz.volunteer.mowroute.ui.screens.HomeScreen
import nz.volunteer.mowroute.ui.settings.SettingsScreen

/** Screen routes. Placeholders are replaced milestone by milestone. */
object Routes {
    const val HOME = "home"
    const val SCAN = "scan"
    const val SCAN_TEST_ARG = "test"
    const val SCAN_ROUTE = "$SCAN?$SCAN_TEST_ARG={$SCAN_TEST_ARG}"
    const val REVIEW_ARG = "runId"
    const val REVIEW_ROUTE = "review/{$REVIEW_ARG}"
    const val PLAN_ROUTE = "plan/{$REVIEW_ARG}"
    const val DELIVERY_ROUTE = "delivery/{$REVIEW_ARG}"
    const val SUMMARY_ROUTE = "summary/{$REVIEW_ARG}"
    const val PLAN = "plan"
    const val SETTINGS = "settings"

    fun scan(withTestImages: Boolean = false) = "$SCAN?$SCAN_TEST_ARG=$withTestImages"

    fun review(runId: Long) = "review/$runId"

    fun plan(runId: Long) = "plan/$runId"

    fun delivery(runId: Long) = "delivery/$runId"

    fun summary(runId: Long) = "summary/$runId"
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            val home: HomeViewModel = viewModel()
            val sheets by home.sheets.collectAsStateWithLifecycle()
            HomeScreen(
                sheets = sheets,
                onOpenSheet = { run ->
                    when (run.status) {
                        RunEntity.STATUS_OPEN -> nav.navigate(Routes.review(run.id))
                        RunEntity.STATUS_REVIEWED -> nav.navigate(Routes.plan(run.id))
                        else -> nav.navigate(Routes.summary(run.id))
                    }
                },
                onScan = { nav.navigate(Routes.scan()) },
                onDeleteSheet = { run -> home.deleteRun(run.id) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(
            route = Routes.SCAN_ROUTE,
            arguments = listOf(
                navArgument(Routes.SCAN_TEST_ARG) {
                    type = NavType.BoolType
                    defaultValue = false
                },
            ),
        ) { entry ->
            ScanScreen(
                startWithTestImages = entry.arguments?.getBoolean(Routes.SCAN_TEST_ARG) ?: false,
                onBack = { nav.popBackStack() },
                onReview = { runId ->
                    nav.navigate(Routes.review(runId)) { popUpTo(Routes.HOME) }
                },
            )
        }
        composable(
            route = Routes.REVIEW_ROUTE,
            arguments = listOf(navArgument(Routes.REVIEW_ARG) { type = NavType.LongType }),
        ) { entry ->
            ReviewScreen(
                onBack = { nav.popBackStack() },
                onFinished = {
                    // Review done: go straight to the route, where Start delivery is.
                    val id = entry.arguments?.getLong(Routes.REVIEW_ARG) ?: return@ReviewScreen
                    nav.navigate(Routes.plan(id)) { popUpTo(Routes.HOME) }
                },
            )
        }
        composable(
            route = Routes.PLAN_ROUTE,
            arguments = listOf(navArgument(Routes.REVIEW_ARG) { type = NavType.LongType }),
        ) {
            PlanScreen(
                onBack = { nav.popBackStack() },
                onStartDelivery = { id -> nav.navigate(Routes.delivery(id)) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(
            route = Routes.DELIVERY_ROUTE,
            arguments = listOf(navArgument(Routes.REVIEW_ARG) { type = NavType.LongType }),
        ) { entry ->
            DeliveryScreen(
                onBack = { nav.popBackStack() },
                onFinished = {
                    val id = entry.arguments?.getLong(Routes.REVIEW_ARG) ?: return@DeliveryScreen
                    nav.navigate(Routes.summary(id)) { popUpTo(Routes.HOME) }
                },
            )
        }
        composable(
            route = Routes.SUMMARY_ROUTE,
            arguments = listOf(navArgument(Routes.REVIEW_ARG) { type = NavType.LongType }),
        ) { entry ->
            val id = entry.arguments?.getLong(Routes.REVIEW_ARG) ?: 0L
            SummaryScreen(
                onHome = { nav.popBackStack(Routes.HOME, inclusive = false) },
                onPlan = { nav.navigate(Routes.plan(id)) },
                onDeliver = { nav.navigate(Routes.delivery(id)) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onLoadTestImages = { nav.navigate(Routes.scan(withTestImages = true)) },
            )
        }
    }
}
