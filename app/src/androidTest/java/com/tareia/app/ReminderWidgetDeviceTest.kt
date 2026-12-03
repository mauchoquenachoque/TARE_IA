package com.tareia.app
import android.content.*
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
class ReminderWidgetDeviceTest {
 private val base=InstrumentationRegistry.getInstrumentation().targetContext
 private val names=mutableSetOf<String>()
 private val context=object: ContextWrapper(base) {
  override fun getSharedPreferences(name: String,mode: Int): SharedPreferences {
   val file="audit_reminder_widget_$name";names+=file;return base.getSharedPreferences(file,mode)
  }
 }
 private val a="widget-a@example.invalid"
 private val b="widget-b@example.invalid"
 private fun activate(email: String) {
  SecureTokenStore.writeProtected(AccountStorage.bound(context,""),AccountStorage.META,"active_email",email)
  AccountStorage.preferences(context).edit().putString("session","pin").commit()
 }
 @After fun cleanup() {names.forEach {base.getSharedPreferences(it,0).edit().clear().commit()}}
 @Test fun reminderSettingsPersistAndAreIsolatedByProfile() {
  activate(a);val scoped=AccountStorage.bound(context,a)
  val options=ReminderOptions(true,8*60+45,false)
  ReminderOptionsStore.save(scoped,options)
  AppStore.save(scoped,AppSnapshot())
  assertEquals(options,ReminderOptionsStore.load(scoped))
  activate(b);assertEquals(ReminderOptions(),ReminderOptionsStore.load(context))
  try {ReminderOptionsStore.save(scoped,ReminderOptions());fail("Old account must not save")} catch(_: IllegalArgumentException) {}
  activate(a);assertEquals(options,ReminderOptionsStore.load(context))
 }
 @Test fun widgetCompletionPersistsOnceWithoutTouchingOtherProfile() {
  val task=TaskItem(id="same",title="Ficticia",dueDate="2030-01-01")
  activate(a);val scoped=AccountStorage.bound(context,a)
  AppStore.save(scoped,AppSnapshot(tasks=listOf(task)))
  val binding=WidgetBinding(a,true);val revision=WidgetCompletion.revision(task);val owner=WidgetCompletion.hash(a)
  assertTrue(WidgetCompletion.completeForBinding(context,binding,task.id,revision,owner))
  assertEquals("Completada",AppStore.load(scoped).tasks.single().status)
  assertFalse(WidgetCompletion.completeForBinding(context,binding,task.id,revision,owner))
  activate(b);AppStore.save(context,AppSnapshot(tasks=listOf(task)))
  assertFalse(WidgetCompletion.completeForBinding(context,binding,task.id,revision,owner))
  assertEquals("Pendiente",AppStore.load(context).tasks.single().status)
  assertFalse(WidgetCompletion.completeForBinding(context,WidgetBinding(b,false),task.id,revision,WidgetCompletion.hash(b)))
  assertFalse(WidgetCompletion.completeForBinding(context,WidgetBinding(b,true),task.id,revision,"wrong"))
 }
}
