import { X } from "lucide-react";
import { useEffect, useId, useRef, type PropsWithChildren } from "react";

interface DialogProps extends PropsWithChildren {
  open: boolean;
  title: string;
  description?: string;
  onClose: () => void;
}

export function Dialog({
  open,
  title,
  description,
  onClose,
  children,
}: DialogProps) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const id = useId();
  const titleId = `${id}-title`;
  const descriptionId = `${id}-description`;

  useEffect(() => {
    const dialog = dialogRef.current;
    if (!dialog) return;

    if (open && !dialog.open) {
      dialog.showModal();
    } else if (!open && dialog.open) {
      dialog.close();
    }
  }, [open]);

  return (
    <dialog
      aria-describedby={description ? descriptionId : undefined}
      aria-labelledby={titleId}
      className="w-[min(34rem,calc(100%-2rem))] rounded-panel border border-slate-200 p-0 text-slate-900 shadow-popover backdrop:bg-slate-950/40"
      onClose={onClose}
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      ref={dialogRef}
    >
      <div className="flex items-start justify-between gap-6 border-b border-slate-200 px-6 py-5">
        <div>
          <h2 className="text-base font-semibold" id={titleId}>
            {title}
          </h2>
          {description && (
            <p className="mt-1 text-sm text-slate-500" id={descriptionId}>
              {description}
            </p>
          )}
        </div>
        <button
          aria-label="Close dialog"
          className="rounded p-1 text-slate-500 hover:bg-slate-100 hover:text-slate-800"
          onClick={onClose}
          type="button"
        >
          <X aria-hidden="true" size={18} />
        </button>
      </div>
      <div className="px-6 py-5">{children}</div>
    </dialog>
  );
}
