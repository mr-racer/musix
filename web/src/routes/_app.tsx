import { createFileRoute, Outlet, redirect, useRouterState } from "@tanstack/react-router";
import { authReady } from "../api/auth";
import { Shell } from "../ui/Shell";

/** Everything behind sign-in. The guard waits for the first refresh (the cookie). */
export const Route = createFileRoute("/_app")({
  beforeLoad: async ({ location }) => {
    if ((await authReady()) !== "in") throw redirect({ to: "/login", search: { next: location.href } });
  },
  component: AppLayout,
});

// Welcome has its own header. Keep the player navigation and hotkeys off this screen.
function AppLayout() {
  const welcome = useRouterState({ select: (s) => s.matches.some((m) => m.routeId === "/_app/welcome") });
  return welcome ? <Outlet /> : <Shell />;
}
