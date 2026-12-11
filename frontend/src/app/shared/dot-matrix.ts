import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * Text drawn like the amber LED departure boards at Linz AG stops: a 5×7 dot font in one SVG. The real text stays in
 * the DOM for screen readers, tests and copy-paste; the SVG is decorative. Lit dots come on in a short wave from the
 * left (the screen's one motion); with reduced motion they are simply on.
 */
const GLYPHS: Record<string, string[]> = {
  '0': ['01110', '10001', '10011', '10101', '11001', '10001', '01110'],
  '1': ['00100', '01100', '00100', '00100', '00100', '00100', '01110'],
  '2': ['01110', '10001', '00001', '00010', '00100', '01000', '11111'],
  '3': ['11111', '00010', '00100', '00010', '00001', '10001', '01110'],
  '4': ['00010', '00110', '01010', '10010', '11111', '00010', '00010'],
  '5': ['11111', '10000', '11110', '00001', '00001', '10001', '01110'],
  '6': ['00110', '01000', '10000', '11110', '10001', '10001', '01110'],
  '7': ['11111', '00001', '00010', '00100', '01000', '01000', '01000'],
  '8': ['01110', '10001', '10001', '01110', '10001', '10001', '01110'],
  '9': ['01110', '10001', '10001', '01111', '00001', '00010', '01100'],
  ':': ['0', '0', '1', '0', '1', '0', '0'],
  '-': ['000', '000', '000', '111', '000', '000', '000'],
  ' ': ['00', '00', '00', '00', '00', '00', '00'],
};

interface Dot {
  x: number;
  y: number;
  on: boolean;
  delay: number;
}

@Component({
  selector: 'app-dot-matrix',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<span class="visually-hidden">{{ text() }}</span
    ><svg
      aria-hidden="true"
      focusable="false"
      [attr.viewBox]="'-0.5 -0.5 ' + grid().width + ' 7'"
      [style.aspect-ratio]="grid().width + ' / 7'"
    >
      @for (d of grid().dots; track $index) {
        <circle
          [attr.cx]="d.x"
          [attr.cy]="d.y"
          r="0.36"
          [class.on]="d.on"
          [style.animation-delay.ms]="d.on ? d.delay : null"
        />
      }
    </svg>`,
  styles: `
    :host {
      display: inline-flex;
      vertical-align: middle;
      line-height: 0;
    }
    svg {
      height: 1em;
      width: auto;
      overflow: visible;
    }
    circle {
      fill: var(--led-off);
    }
    circle.on {
      fill: var(--led);
      animation: led-on var(--dur-page) var(--ease-out) backwards;
    }
    @keyframes led-on {
      from {
        fill: var(--led-off);
      }
    }
  `,
})
export class DotMatrix {
  readonly text = input.required<string>();

  protected readonly grid = computed(() => {
    const chars = [...this.text()].map((c) => GLYPHS[c] ?? GLYPHS[' ']);
    const dots: Dot[] = [];
    let x0 = 0;
    for (const rows of chars) {
      const w = rows[0].length;
      rows.forEach((row, y) =>
        [...row].forEach((bit, x) => dots.push({ x: x0 + x, y, on: bit === '1', delay: 0 })),
      );
      x0 += w + 1;
    }
    const width = Math.max(1, x0 - 1);
    // A wave from the left with a little jitter, about half a second in total.
    for (const d of dots) {
      d.delay = Math.round((d.x / width) * 420 + ((d.x * 7 + d.y * 13) % 5) * 18);
    }
    return { width, dots };
  });
}
