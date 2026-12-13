import { createFileRoute, redirect } from "@tanstack/react-router";
import { authReady, useAuth } from "../api/auth";
import { homeQuery, instanceQuery } from "../api/queries";
import { HomePage } from "../home/HomePage";
import { LandingPage } from "../landing/LandingPage";
import { Shell } from "../ui/Shell";

export const Route = createFileRoute("/")({
  beforeLoad: async ({ context }) => {
    const status = await authReady();
    if (status === "in") {
      await context.queryClient.ensureQueryData(homeQuery);
      return;
    }
    const inst = await context.queryClient.ensureQueryData(instanceQuery);
    if (inst.setupRequired) throw redirect({ to: "/setup" });
  },
  component: RootIndex,
});

function RootIndex() {
  const status = useAuth((s) => s.status);
  if (status === "in") {
    return (
      <Shell>
        <HomePage />
      </Shell>
    );
  }
  if (status === "out") return <LandingPage />;
  return <div style={{ minHeight: "100vh", background: "#0b0b10" }} />;
}
