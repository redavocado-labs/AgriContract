import { Component, createRef, type ReactNode } from "react"
import { reportClientFailure } from "@/shared/api/telemetry"
import { Button, buttonVariants } from "@/shared/ui/button"

interface Props {
  children: ReactNode
  scope: "app" | "route"
  resetKey?: string
}

interface State {
  failed: boolean
  resetKey?: string
}

export class RenderErrorBoundary extends Component<Props, State> {
  state: State = { failed: false, resetKey: this.props.resetKey }
  private readonly heading = createRef<HTMLHeadingElement>()

  static getDerivedStateFromError(): Partial<State> {
    return { failed: true }
  }

  static getDerivedStateFromProps(props: Props, state: State): State | null {
    return props.resetKey === state.resetKey ? null : { failed: false, resetKey: props.resetKey }
  }

  componentDidCatch() {
    reportClientFailure({ category: "render", scope: this.props.scope })
    this.heading.current?.focus()
  }

  render() {
    if (!this.state.failed) return this.props.children
    return (
      <main className="mx-auto max-w-xl px-6 py-16 text-text-primary">
        <div
          role="alert"
          className="rounded-md border-[0.5px] border-border bg-surface px-5 py-8 text-center"
        >
          <span
            aria-hidden="true"
            className="ms mb-3 inline-block text-4xl text-danger"
          >
            error
          </span>
          <h1
            ref={this.heading}
            tabIndex={-1}
            className="mb-1 text-body-sm font-medium text-text-primary focus:outline-none"
          >
            Không thể hiển thị trang
          </h1>
          <p className="mb-4 text-caption text-text-secondary">
            Vui lòng tải lại trang để tiếp tục.
          </p>
          <div className="flex flex-wrap items-center justify-center gap-3">
            <Button
              type="button"
              onClick={() => window.location.reload()}
            >
              Tải lại trang
            </Button>
            <a
              className={buttonVariants({ variant: "outline" })}
              href="/"
            >
              Về trang chủ
            </a>
          </div>
        </div>
      </main>
    )
  }
}
