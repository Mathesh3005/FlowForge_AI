import { Settings } from "lucide-react";
import { PagePlaceholder } from "./PagePlaceholder";

export function SettingsPage() {
  return (
    <PagePlaceholder
      description="Configure workspace preferences and account settings."
      icon={Settings}
      title="Settings"
    />
  );
}
