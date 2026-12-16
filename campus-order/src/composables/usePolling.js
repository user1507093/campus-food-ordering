import { onBeforeUnmount, onMounted } from 'vue'

/**
 * 页面可见时定时刷新，窗口重新聚焦立即刷新，页面隐藏暂停。
 * 自带防重入：上一次刷新未完成时不会叠加请求。
 */
export function usePolling(callback, interval = 8000) {
  let timer = null
  let running = false

  async function run() {
    if (running || document.visibilityState !== 'visible') return
    running = true
    try {
      await callback()
    } catch {
      /* 轮询失败静默处理，等待下一次或聚焦重试 */
    } finally {
      running = false
    }
  }

  function start() {
    stop()
    timer = setInterval(run, interval)
  }

  function stop() {
    if (timer) {
      clearInterval(timer)
      timer = null
    }
  }

  function onVisible() {
    if (document.visibilityState === 'visible') {
      run()
    }
  }

  onMounted(() => {
    start()
    window.addEventListener('focus', onVisible)
    document.addEventListener('visibilitychange', onVisible)
  })

  onBeforeUnmount(() => {
    stop()
    window.removeEventListener('focus', onVisible)
    document.removeEventListener('visibilitychange', onVisible)
  })

  return { run, start, stop }
}
