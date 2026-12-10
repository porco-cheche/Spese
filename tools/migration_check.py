#!/usr/bin/env python3
"""SQLite checks using actual migration/DAO statements from Kotlin; not a Room instrumentation test."""
import re, sqlite3
from pathlib import Path
source = (Path(__file__).resolve().parents[1] / 'app/src/main/java/dev/spese/tracker/Data.kt').read_text()
db = sqlite3.connect(':memory:')
db.executescript('''CREATE TABLE expenses(id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, amountCents INTEGER NOT NULL, merchant TEXT NOT NULL, category TEXT NOT NULL, isCash INTEGER NOT NULL, timestamp INTEGER NOT NULL, smsKey TEXT); CREATE UNIQUE INDEX index_expenses_smsKey ON expenses(smsKey); CREATE TABLE merchant_rules(merchant TEXT NOT NULL PRIMARY KEY, category TEXT NOT NULL);''')
db.executemany('INSERT INTO expenses VALUES (?,?,?,?,?,?,?)', [(1,170,'SCONOSCIUTO','Altro',0,1,'v2:1'),(2,519,'SCONOSCIUTO','Spesa',0,2,'v2:2'),(3,690,'ACME','Altro',0,3,'v2:3'),(4,100,'ACME','Altro',1,4,None),(5,100,'PERSONAL','Altro',0,5,'v2:5')])
db.execute("INSERT INTO merchant_rules VALUES ('PERSONAL','Altro')")
for sql in re.findall(r'db\.execSQL\("([^\"]+)"\)',source): db.execute(sql)
count = 0
def check(value):
    global count
    assert value
    count += 1

def query(name, **args):
    sql = re.search(r'@Query\("([^\"]+)"\)\s+suspend fun '+name+r'\(',source).group(1)
    return db.execute(sql,args)
check(db.execute('SELECT COUNT(*) FROM expenses').fetchone()[0]==5)
check(db.execute('SELECT categoryLocked FROM expenses WHERE id=2').fetchone()[0]==1)
check(db.execute('SELECT categoryLocked FROM expenses WHERE id=5').fetchone()[0]==1)
check(db.execute('SELECT SUM(lookupEligible) FROM expenses').fetchone()[0]==0)
check(query('recover',id=1,merchant='TRENITALIA',category='Trasporti',eligible=1,amount=170).rowcount==1)
check(db.execute('SELECT merchant,category FROM expenses WHERE id=1').fetchone()==('TRENITALIA','Trasporti'))
check(query('recover',id=2,merchant='UNICOOP',category='Casa',eligible=1,amount=519).rowcount==1)
check(db.execute('SELECT merchant,category FROM expenses WHERE id=2').fetchone()==('UNICOOP','Spesa'))
check(query('recover',id=1,merchant='BAD',category='Casa',eligible=1,amount=170).rowcount==0)
check(query('recover',id=2,merchant='BAD',category='Casa',eligible=1,amount=999).rowcount==0)
query('enableLookup',id=3,merchant='ACME')
check(query('applyOnline',merchant='ACME',category='Shopping').rowcount==1)
check(db.execute('SELECT category FROM expenses WHERE id=4').fetchone()[0]=='Altro')
check(query('priorCategories',merchant='ACME').fetchall()==[('Shopping',)])
query('editMerchant',id=3,merchant='ACME CORRETTO',category='Casa')
check(db.execute('SELECT merchantLocked,categoryLocked,lookupEligible FROM expenses WHERE id=3').fetchone()==(1,1,0))
check(query('applyOnline',merchant='ACME CORRETTO',category='Shopping').rowcount==0)
check(db.execute('SELECT SUM(amountCents) FROM expenses').fetchone()[0]==1579)
print(f'OK: {count} SQLite checks (migration, amounts, protection of corrections, updates)')
check(db.execute('SELECT COUNT(*) FROM expenses WHERE note = ? AND manualEdited = 0', ('',)).fetchone()[0] == 5)
check(db.execute('SELECT COUNT(*) FROM cash_entries').fetchone()[0] == 0)
check(db.execute('SELECT COUNT(*) FROM custom_categories').fetchone()[0] == 0)
db.execute("INSERT INTO cash_entries(amountCents,timestamp,label,initial) VALUES(10000,100,'Saldo iniziale',1)")
db.execute("INSERT INTO cash_entries(amountCents,timestamp,label,initial) VALUES(-100,101,'Rettifica',0)")
check(db.execute('SELECT SUM(amountCents) FROM cash_entries').fetchone()[0] == 9900)
check(db.execute('SELECT COUNT(*) FROM cash_entries WHERE initial=1').fetchone()[0] == 1)
db.execute("INSERT INTO custom_categories VALUES ('Musica',4280000000,'Svago')")
check(db.execute('SELECT glyph FROM custom_categories WHERE name=?', ('Musica',)).fetchone()[0] == 'Svago')
db.execute("UPDATE expenses SET category='Musica',note='Nota',manualEdited=1 WHERE id=4")
check(db.execute('SELECT category,note,manualEdited,smsKey FROM expenses WHERE id=4').fetchone() == ('Musica','Nota',1,None))
check(db.execute('SELECT SUM(amountCents) FROM expenses').fetchone()[0] == 1579)
print(f'OK: {count} SQLite checks in total, migrations 1→2→3')
