import { Users } from "lucide-react";
import { PagePlaceholder } from "./PagePlaceholder";

export function EmployeesPage() {
  return (
    <PagePlaceholder
      description="Manage the employees and membership access associated with your workspace."
      icon={Users}
      title="Employees"
    />
  );
}
