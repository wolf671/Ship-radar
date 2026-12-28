import { definePreset } from '@openng/optimus-ui-themes';
import base from '@openng/optimus-ui-themes/aura/base';
import button from '@openng/optimus-ui-themes/aura/button';
import dialog from '@openng/optimus-ui-themes/aura/dialog';
import dock from '@openng/optimus-ui-themes/aura/dock';
import megamenu from '@openng/optimus-ui-themes/aura/megamenu';
import popover from '@openng/optimus-ui-themes/aura/popover';
import skeleton from '@openng/optimus-ui-themes/aura/skeleton';
import tabs from '@openng/optimus-ui-themes/aura/tabs';
import toast from '@openng/optimus-ui-themes/aura/toast';
import tooltip from '@openng/optimus-ui-themes/aura/tooltip';

/**
 * Aura with the colours of src/styles/tokens.scss. The tokens change with the theme, so both colour schemes of Aura get
 * the same values: those of its dark scheme, which takes every colour from this scale.
 */
const surface = {
  0: 'var(--text)',
  50: 'var(--text)',
  100: 'var(--text)',
  200: 'var(--text)',
  300: 'var(--text)',
  400: 'var(--muted)',
  500: 'var(--muted)',
  600: 'var(--border)',
  700: 'var(--border)',
  800: 'var(--raised)',
  900: 'var(--surface)',
  950: 'var(--bg)',
};
const scheme = {
  ...base.semantic!.colorScheme!.dark,
  surface,
  primary: {
    color: 'var(--accent)',
    contrastColor: 'var(--on-accent)',
    hoverColor: 'var(--accent)',
    activeColor: 'var(--accent)',
  },
  highlight: {
    background: 'var(--raised)',
    focusBackground: 'var(--raised)',
    color: 'var(--text)',
    focusColor: 'var(--text)',
  },
};

/** Only the components that are used: each one adds to the first download. */
export const preset = definePreset(
  {
    ...base,
    components: { button, dialog, dock, megamenu, popover, skeleton, tabs, toast, tooltip },
  },
  {
    primitive: {
      borderRadius: {
        sm: 'var(--radius-control)',
        md: 'var(--radius-control)',
        xl: 'var(--radius-panel)',
      },
    },
    semantic: {
      transitionDuration: '180ms',
      focusRing: { width: '2px', color: 'var(--accent)' },
      overlay: {
        popover: { borderRadius: 'var(--radius-panel)', shadow: 'var(--shadow)' },
        modal: { shadow: 'var(--shadow)' },
        navigation: { shadow: 'var(--shadow)' },
      },
      colorScheme: { light: scheme, dark: scheme },
    },
    components: {
      dock: {
        root: { background: 'var(--glass)', borderColor: 'var(--border)', padding: '4px' },
        item: { padding: '0', size: '44px' },
      },
      skeleton: {
        colorScheme: { light: skeleton.colorScheme!.dark, dark: skeleton.colorScheme!.dark },
      },
      toast: { colorScheme: { light: toast.colorScheme!.dark, dark: toast.colorScheme!.dark } },
    },
  },
);
